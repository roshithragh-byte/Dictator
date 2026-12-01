package com.fieldflow.watcher

import com.fieldflow.data.CaptureActionDao
import com.fieldflow.data.CaptureActionEntity
import com.fieldflow.data.CaptureSettings
import com.fieldflow.data.FieldFlowDao
import com.fieldflow.data.RecordingEntity
import com.fieldflow.data.RecordingFtsEntity
import com.fieldflow.data.RecordingStatus
import com.fieldflow.transform.CaptureRoutingEngine
import com.fieldflow.transform.RouteOutcomeType
import com.fieldflow.transform.RoutingDecision
import java.util.UUID

data class CaptureExecutionResult(
    val actionId: String,
    val recordingId: String,
    val decision: RoutingDecision,
    val summaryBanner: String,
    val savedFileUri: String,
    val savedFileName: String,
    val localFilePath: String,
    val scheduledReminderCount: Int
)

/**
 * Coordinates the full voice-to-action execution pipeline:
 * Raw transcript -> CaptureRoutingEngine -> Dual-Action execution (Reminders + Markdown File)
 * -> Room ledger + FTS indexing -> Confirmation summary + 1-tap Undo rollback.
 */
class CaptureActionOrchestrator(
    private val routingEngine: CaptureRoutingEngine,
    private val noteFileWriter: NoteFileWriter,
    private val reminderExecutor: ReminderExecutor,
    private val fieldFlowDao: FieldFlowDao,
    private val captureActionDao: CaptureActionDao
) {

    suspend fun processAndExecute(
        rawTranscript: String,
        settings: CaptureSettings,
        recordingId: String = UUID.randomUUID().toString(),
        audioPath: String = "",
        durationMs: Long = 0L
    ): Result<CaptureExecutionResult> {
        val decisionResult = routingEngine.process(
            rawTranscript = rawTranscript,
            preferredExtension = settings.fileExtension
        )
        val decision = decisionResult.getOrElse { return Result.failure(it) }

        val actionId = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()

        // Route A: Tasks & Reminders
        val scheduled = if (decision.reminders.isNotEmpty()) {
            reminderExecutor.scheduleAll(decision.reminders, settings.defaultCalendarId)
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

            fieldFlowDao.upsertRecording(
                RecordingEntity(
                    id = recordingId,
                    folderId = "Dictator",
                    title = decision.textFile.title.ifBlank { savedName.substringBeforeLast('.') },
                    audioPath = audioPath,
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
            isUndone = false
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
                scheduledReminderCount = scheduled.scheduledCount
            )
        )
    }

    suspend fun undoAction(actionId: String): Boolean {
        val action = captureActionDao.getActionById(actionId) ?: return false
        if (action.isUndone) return true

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

        captureActionDao.markUndone(actionId)
        return true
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
