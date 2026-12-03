package com.fieldflow.watcher

import com.fieldflow.data.CaptureActionDao
import com.fieldflow.data.CaptureActionEntity
import com.fieldflow.data.CaptureSettings
import com.fieldflow.data.DictatorStoragePaths
import com.fieldflow.data.FieldFlowDao
import com.fieldflow.data.RecordingEntity
import com.fieldflow.data.RecordingFtsEntity
import com.fieldflow.data.RecordingStatus
import com.fieldflow.data.UndoState
import com.fieldflow.transform.CaptureRoutingEngine
import com.fieldflow.transform.RoutingDecision
import java.io.File
import java.util.UUID

data class CaptureExecutionResult(
    val actionId: String,
    val recordingId: String,
    val decision: RoutingDecision,
    val summaryBanner: String,
    val savedFileUri: String,
    val savedFileName: String,
    val localFilePath: String,
    val scheduledReminderCount: Int,
    val safFallbackWarning: String? = null
)

/**
 * Coordinates the full voice-to-action execution pipeline:
 * Raw transcript -> CaptureRoutingEngine -> Dual-Action execution (Reminders + Markdown File)
 * -> Room ledger + FTS indexing -> Confirmation summary + crash-safe 1-tap Undo rollback.
 */
class CaptureActionOrchestrator(
    private val routingEngine: CaptureRoutingEngine,
    private val noteFileWriter: NoteFileWriter,
    private val reminderExecutor: ReminderExecutor,
    private val fieldFlowDao: FieldFlowDao,
    private val captureActionDao: CaptureActionDao,
    private val appFilesDir: File? = null
) {

    suspend fun processAndExecute(
        rawTranscript: String,
        settings: CaptureSettings,
        recordingId: String = UUID.randomUUID().toString(),
        audioPath: String = "",
        durationMs: Long = 0L,
        audioOwnedByAction: Boolean = true
    ): Result<CaptureExecutionResult> {
        val decisionResult = routingEngine.process(
            rawTranscript = rawTranscript,
            preferredExtension = settings.fileExtension
        )
        val decision = decisionResult.getOrElse { return Result.failure(it) }

        val actionId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        // Mirror recorded audio (if captured) into the app's dedicated Recordings folder
        var finalAudioPath = audioPath
        var savedAudioUri = ""
        var localAudioPath = ""
        var safFallbackWarning: String? = null
        if (audioPath.isNotBlank()) {
            val audioFile = File(audioPath)
            if (audioFile.exists() && audioFile.length() > 0L) {
                val mirroredAudio = noteFileWriter.mirrorAudioRecording(
                    sourceAudioFile = audioFile,
                    treeUriString = settings.saveTreeUri
                )
                if (mirroredAudio != null) {
                    finalAudioPath = mirroredAudio.localFilePath
                    savedAudioUri = mirroredAudio.contentUri
                    localAudioPath = mirroredAudio.localFilePath
                    if (safFallbackWarning == null && mirroredAudio.safFallbackWarning != null) {
                        safFallbackWarning = mirroredAudio.safFallbackWarning
                    }
                } else {
                    localAudioPath = audioPath
                }
            }
        }
        val ownsAudio = audioOwnedByAction && localAudioPath.isNotBlank() && isOwnedAudioPath(localAudioPath)

        // Route A: Tasks & Reminders
        val scheduled = if (decision.reminders.isNotEmpty()) {
            reminderExecutor.scheduleAll(
                reminders = decision.reminders,
                preferredCalendarId = settings.defaultCalendarId,
                calendarSyncEnabled = settings.calendarSyncEnabled
            )
        } else {
            ScheduledRemindersResult(0, emptyList(), emptyList())
        }

        // Route B: Structured Text File & Notes
        var savedUri = ""
        var savedName = ""
        var localPath = ""
        if (decision.textFile.createFile && decision.textFile.markdownBody.isNotBlank()) {
            val saved = noteFileWriter.writeNote(
                fileName = decision.textFile.filename,
                content = decision.textFile.markdownBody,
                treeUriString = settings.saveTreeUri
            )
            savedUri = saved.contentUri
            savedName = saved.fileName
            localPath = saved.localFilePath
            if (safFallbackWarning == null && saved.safFallbackWarning != null) {
                safFallbackWarning = saved.safFallbackWarning
            }

            fieldFlowDao.upsertRecording(
                RecordingEntity(
                    id = recordingId,
                    folderId = "Dictator",
                    title = decision.textFile.title.ifBlank { savedName.substringBeforeLast('.') },
                    audioPath = finalAudioPath,
                    txtPath = localPath,
                    durationMs = durationMs,
                    createdAtEpochMs = now,
                    status = RecordingStatus.TRANSCRIBED.name
                )
            )
            fieldFlowDao.upsertFts(
                RecordingFtsEntity(
                    recordingId = recordingId,
                    title = decision.textFile.title.ifBlank { savedName },
                    rawText = decision.cleanedTranscript,
                    structuredText = decision.textFile.markdownBody
                )
            )
        }

        val summary = buildSummaryText(scheduled.scheduledCount, savedName)
        val actionEntity = CaptureActionEntity(
            id = actionId,
            recordingId = recordingId,
            routeType = decision.routeType.name,
            cleanedTranscript = decision.cleanedTranscript,
            summaryText = summary,
            reminderCount = scheduled.scheduledCount,
            reminderTitles = decision.reminders.joinToString(" | ") { it.title },
            calendarEventIdsCsv = scheduled.calendarEventIds.joinToString(","),
            reminderWorkIdsCsv = scheduled.workRequestIds.joinToString(","),
            savedFileUri = savedUri,
            savedFileName = savedName,
            localFilePath = localPath,
            markdownBody = decision.textFile.markdownBody,
            createdAtEpochMs = now,
            isUndone = false,
            savedAudioUri = savedAudioUri,
            localAudioPath = localAudioPath,
            audioOwnedByAction = ownsAudio,
            undoState = UndoState.ACTIVE
        )
        captureActionDao.upsertAction(actionEntity)

        return Result.success(
            CaptureExecutionResult(
                actionId = actionId,
                recordingId = recordingId,
                decision = decision,
                summaryBanner = summary,
                savedFileUri = savedUri,
                savedFileName = savedName,
                localFilePath = localPath,
                scheduledReminderCount = scheduled.scheduledCount,
                safFallbackWarning = safFallbackWarning
            )
        )
    }

    /**
     * Crash-safe, double-tap-safe Undo:
     * 1. Atomically transitions ACTIVE -> UNDOING in Room (tryBeginUndo).
     * 2. Executes idempotent external deletes (reminders, note, owned audio).
     * 3. Marks UNDONE. If killed mid-flight, [resumeInterruptedUndos] finishes on next launch.
     */
    suspend fun undoAction(actionId: String): Boolean {
        val claimed = captureActionDao.tryBeginUndo(actionId)
        if (claimed == 0) {
            val existing = captureActionDao.getActionById(actionId) ?: return false
            return existing.undoState == UndoState.UNDONE || existing.isUndone
        }
        val action = captureActionDao.getActionById(actionId) ?: return false
        executeUndoSteps(action)
        captureActionDao.markUndone(actionId)
        return true
    }

    /**
     * Startup sweep for actions left in [UndoState.UNDOING] after a process kill mid-Undo.
     */
    suspend fun resumeInterruptedUndos(): Int {
        val pending = captureActionDao.getUndoingActions()
        for (action in pending) {
            executeUndoSteps(action)
            captureActionDao.markUndone(action.id)
        }
        return pending.size
    }

    private suspend fun executeUndoSteps(action: CaptureActionEntity) {
        val eventIds = action.calendarEventIdsCsv
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
        val workIds = action.reminderWorkIdsCsv
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (eventIds.isNotEmpty() || workIds.isNotEmpty()) {
            reminderExecutor.undoAll(eventIds, workIds)
        }

        if (action.savedFileUri.isNotBlank() || action.localFilePath.isNotBlank()) {
            noteFileWriter.deleteNote(action.savedFileUri, action.localFilePath)
            fieldFlowDao.deleteRecordingById(action.recordingId)
        }

        if (action.audioOwnedByAction && isOwnedAudioPath(action.localAudioPath)) {
            noteFileWriter.deleteAudio(action.savedAudioUri, action.localAudioPath)
        }
    }

    private fun isOwnedAudioPath(localAudioPath: String): Boolean {
        if (localAudioPath.isBlank()) return false
        val target = File(localAudioPath)
        val baseFilesDir = appFilesDir
        if (baseFilesDir != null) {
            return DictatorStoragePaths.isInsideRecordingsDir(baseFilesDir, target)
        }
        val canonical = runCatching { target.canonicalPath }.getOrNull() ?: return false
        val marker = "${File.separator}${DictatorStoragePaths.APP_FOLDER_NAME}${File.separator}${DictatorStoragePaths.RECORDINGS_SUBDIR}${File.separator}"
        return canonical.contains(marker)
    }

    companion object {
        fun buildSummaryText(reminderCount: Int, savedFileName: String): String {
            val parts = mutableListOf<String>()
            if (reminderCount > 0) {
                val label = if (reminderCount == 1) "Reminder" else "Reminders"
                parts.add("Added $reminderCount $label")
            }
            if (savedFileName.isNotBlank()) {
                parts.add("Saved '$savedFileName'")
            }
            return if (parts.isEmpty()) "Captured transcript" else parts.joinToString(" | ")
        }
    }
}
