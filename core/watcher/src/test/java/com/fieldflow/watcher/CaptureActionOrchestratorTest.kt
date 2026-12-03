package com.fieldflow.watcher

import com.fieldflow.data.CaptureActionDao
import com.fieldflow.data.CaptureActionEntity
import com.fieldflow.data.CaptureSettings
import com.fieldflow.data.FieldFlowDao
import com.fieldflow.data.RecordingEntity
import com.fieldflow.data.RecordingFtsEntity
import com.fieldflow.data.StructuredDocEntity
import com.fieldflow.data.TrackMarkEntity
import com.fieldflow.data.TranscriptSegmentEntity
import com.fieldflow.data.UndoState
import com.fieldflow.transform.CaptureRoutingEngine
import com.fieldflow.transform.ExtractedReminder
import com.fieldflow.transform.LocalAiClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class CaptureActionOrchestratorTest {

    private val fixedClock: Clock = Clock.fixed(
        Instant.parse("2026-12-02T10:00:00Z"),
        ZoneId.of("UTC")
    )

    private class FakeNoteFileWriter(
        private val safWarning: String? = null,
        private val deleteStarted: CompletableDeferred<Unit>? = null,
        private val allowDeleteFinish: CompletableDeferred<Unit>? = null
    ) : NoteFileWriter {
        val written = mutableMapOf<String, String>()
        val mirroredAudio = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        val deletedAudio = mutableListOf<String>()

        override suspend fun writeNote(
            fileName: String,
            content: String,
            treeUriString: String?,
            folderSubdir: String
        ): SavedNoteResult {
            written[fileName] = content
            return SavedNoteResult(
                fileName = fileName,
                contentUri = "content://fake/$fileName",
                localFilePath = "/tmp/$fileName",
                safFallbackWarning = safWarning
            )
        }

        override suspend fun mirrorAudioRecording(
            sourceAudioFile: File,
            treeUriString: String?,
            displayName: String
        ): SavedAudioResult {
            mirroredAudio.add(displayName)
            return SavedAudioResult(
                fileName = displayName,
                contentUri = "content://fake/recordings/$displayName",
                localFilePath = "/tmp/Dictator/Recordings/$displayName",
                safFallbackWarning = safWarning
            )
        }

        override suspend fun deleteNote(contentUriString: String, localFilePath: String): Boolean {
            deleteStarted?.complete(Unit)
            allowDeleteFinish?.await()
            deleted.add(contentUriString)
            return true
        }

        override suspend fun deleteAudio(contentUriString: String, localFilePath: String): Boolean {
            deletedAudio.add(localFilePath)
            return true
        }
    }

    private class FakeReminderExecutor : ReminderExecutor {
        val scheduled = mutableListOf<ExtractedReminder>()
        val calendarSyncFlags = mutableListOf<Boolean>()
        val undoneEvents = mutableListOf<Long>()
        val undoneWorks = mutableListOf<String>()

        override suspend fun scheduleAll(
            reminders: List<ExtractedReminder>,
            preferredCalendarId: Long?,
            calendarSyncEnabled: Boolean
        ): ScheduledRemindersResult {
            scheduled.addAll(reminders)
            calendarSyncFlags.add(calendarSyncEnabled)
            return ScheduledRemindersResult(
                scheduledCount = reminders.size,
                calendarEventIds = if (calendarSyncEnabled) reminders.indices.map { (100 + it).toLong() } else emptyList(),
                workRequestIds = reminders.indices.map { "work-$it" }
            )
        }

        override suspend fun undoAll(calendarEventIds: List<Long>, workRequestIds: List<String>) {
            undoneEvents.addAll(calendarEventIds)
            undoneWorks.addAll(workRequestIds)
        }

        override suspend fun listWritableCalendars(): List<DeviceCalendarInfo> = emptyList()
    }

    private class InMemoryCaptureActionDao : CaptureActionDao {
        val actions = mutableMapOf<String, CaptureActionEntity>()

        override fun observeRecentActions(limit: Int): Flow<List<CaptureActionEntity>> =
            flowOf(
                actions.values
                    .filter { !it.isUndone && it.undoState == UndoState.ACTIVE }
                    .sortedByDescending { it.createdAtEpochMs }
                    .take(limit)
            )

        override suspend fun getActionById(id: String): CaptureActionEntity? = actions[id]
        override suspend fun upsertAction(action: CaptureActionEntity) { actions[action.id] = action }

        override suspend fun tryBeginUndo(id: String): Int = synchronized(this) {
            val current = actions[id] ?: return 0
            if (current.isUndone || current.undoState != UndoState.ACTIVE) return 0
            actions[id] = current.copy(undoState = UndoState.UNDOING)
            1
        }

        override suspend fun getUndoingActions(): List<CaptureActionEntity> =
            actions.values.filter { it.undoState == UndoState.UNDOING }

        override suspend fun markUndone(id: String) {
            actions[id]?.let { actions[id] = it.copy(isUndone = true, undoState = UndoState.UNDONE) }
        }

        override suspend fun deleteActionById(id: String) { actions.remove(id) }
    }

    private class InMemoryFieldFlowDao : FieldFlowDao {
        val recordings = mutableMapOf<String, RecordingEntity>()
        override fun observeAllRecordings(): Flow<List<RecordingEntity>> = flowOf(recordings.values.toList())
        override fun observeRecordingsByFolder(folderId: String): Flow<List<RecordingEntity>> = flowOf(emptyList())
        override suspend fun getLatestRecording(): RecordingEntity? = recordings.values.firstOrNull()
        override suspend fun getRecordingById(recordingId: String): RecordingEntity? = recordings[recordingId]
        override suspend fun getSegmentsForRecording(recordingId: String): List<TranscriptSegmentEntity> = emptyList()
        override suspend fun getStructuredDocsForRecording(recordingId: String): List<StructuredDocEntity> = emptyList()
        override suspend fun searchRecordingsFts(ftsQuery: String): List<RecordingEntity> = emptyList()
        override suspend fun getRecordingsByStatuses(statuses: List<String>): List<RecordingEntity> = emptyList()
        override suspend fun updateRecordingStatus(recordingId: String, status: String) {}
        override suspend fun updateRecordingFinalized(recordingId: String, durationMs: Long, status: String) {}
        override suspend fun deleteRecordingById(recordingId: String) { recordings.remove(recordingId) }
        override suspend fun getTrackMarksForRecording(recordingId: String): List<TrackMarkEntity> = emptyList()
        override suspend fun insertTrackMark(trackMark: TrackMarkEntity) {}
        override suspend fun deleteTrackMarkById(trackMarkId: String) {}
        override suspend fun upsertRecording(recording: RecordingEntity) { recordings[recording.id] = recording }
        override suspend fun insertSegments(segments: List<TranscriptSegmentEntity>) {}
        override suspend fun upsertStructuredDoc(doc: StructuredDocEntity) {}
        override suspend fun upsertFts(fts: RecordingFtsEntity) {}
    }

    private class StubOfflineAi : LocalAiClient {
        override suspend fun isLocalNpuAvailable(): Boolean = false
        override suspend fun generate(prompt: String): Result<String> = Result.failure(RuntimeException("Offline"))
    }

    @Test
    fun hybridCaptureCreatesFileAndRemindersAndUndoRevertsBoth() = runBlocking {
        val writer = FakeNoteFileWriter()
        val reminders = FakeReminderExecutor()
        val fieldDao = InMemoryFieldFlowDao()
        val actionDao = InMemoryCaptureActionDao()
        val engine = CaptureRoutingEngine(StubOfflineAi(), fixedClock)

        val orchestrator = CaptureActionOrchestrator(engine, writer, reminders, fieldDao, actionDao)
        val raw = "We finished the latency benchmarks for the audio capture ring buffer and verified zero frame drops across twenty minutes. Remind me to email Sarah the report tomorrow morning."

        val result = orchestrator.processAndExecute(
            raw,
            CaptureSettings(defaultCalendarId = 7L, calendarSyncEnabled = true)
        ).getOrThrow()

        assertEquals(1, result.scheduledReminderCount)
        assertTrue(result.savedFileName.endsWith(".md"))
        assertTrue(result.summaryBanner.contains("Added 1 Reminder"))
        assertTrue(result.summaryBanner.contains("Saved '${result.savedFileName}'"))
        assertEquals(1, writer.written.size)
        assertEquals(1, reminders.scheduled.size)
        assertEquals(1, fieldDao.recordings.size)

        val undone = orchestrator.undoAction(result.actionId)
        assertTrue(undone)
        assertEquals(listOf(100L), reminders.undoneEvents)
        assertEquals(listOf("work-0"), reminders.undoneWorks)
        assertEquals(listOf("content://fake/${result.savedFileName}"), writer.deleted)
        assertTrue(fieldDao.recordings.isEmpty())
        assertTrue(actionDao.getActionById(result.actionId)!!.isUndone)
        assertEquals(UndoState.UNDONE, actionDao.getActionById(result.actionId)!!.undoState)
    }

    @Test
    fun recordedAudioFileIsMirroredToDedicatedFolderAndDeletedOnUndo() = runBlocking {
        val writer = FakeNoteFileWriter()
        val reminders = FakeReminderExecutor()
        val fieldDao = InMemoryFieldFlowDao()
        val actionDao = InMemoryCaptureActionDao()
        val engine = CaptureRoutingEngine(StubOfflineAi(), fixedClock)
        val orchestrator = CaptureActionOrchestrator(engine, writer, reminders, fieldDao, actionDao)

        val tempAudio = kotlin.io.path.createTempFile(prefix = "dictator_test_", suffix = ".m4a").toFile()
        tempAudio.writeBytes(byteArrayOf(1, 2, 3, 4))
        try {
            val raw = "Architecture review notes for dedicated storage directory layout across audio recordings and markdown transcripts."
            val result = orchestrator.processAndExecute(
                rawTranscript = raw,
                settings = CaptureSettings(),
                audioPath = tempAudio.absolutePath
            ).getOrThrow()

            assertEquals(listOf(tempAudio.name), writer.mirroredAudio)
            val savedRec = fieldDao.getRecordingById(result.recordingId)
            assertEquals("/tmp/Dictator/Recordings/${tempAudio.name}", savedRec?.audioPath)

            assertTrue(orchestrator.undoAction(result.actionId))
            assertEquals(listOf("/tmp/Dictator/Recordings/${tempAudio.name}"), writer.deletedAudio)
        } finally {
            tempAudio.delete()
        }
    }

    @Test
    fun undoRefusesToDeleteNonOwnedExternalAudioPath() = runBlocking {
        val writer = FakeNoteFileWriter()
        val reminders = FakeReminderExecutor()
        val fieldDao = InMemoryFieldFlowDao()
        val actionDao = InMemoryCaptureActionDao()
        val engine = CaptureRoutingEngine(StubOfflineAi(), fixedClock)
        val fakeFilesDir = kotlin.io.path.createTempDirectory("dictator_files_dir").toFile()
        val orchestrator = CaptureActionOrchestrator(engine, writer, reminders, fieldDao, actionDao, fakeFilesDir)

        try {
            actionDao.upsertAction(
                CaptureActionEntity(
                    id = "act-external",
                    recordingId = "rec-ext",
                    routeType = "NOTE_ONLY",
                    cleanedTranscript = "Note",
                    summaryText = "Saved note",
                    reminderCount = 0,
                    reminderTitles = "",
                    calendarEventIdsCsv = "",
                    reminderWorkIdsCsv = "",
                    savedFileUri = "content://fake/note.md",
                    savedFileName = "note.md",
                    localFilePath = "/tmp/note.md",
                    markdownBody = "# Note",
                    createdAtEpochMs = 1700000000000L,
                    isUndone = false,
                    savedAudioUri = "content://external/other.m4a",
                    localAudioPath = "/sdcard/Music/important_other_app.m4a",
                    audioOwnedByAction = true,
                    undoState = UndoState.ACTIVE
                )
            )

            assertTrue(orchestrator.undoAction("act-external"))
            assertTrue("External audio must NOT be deleted by Undo", writer.deletedAudio.isEmpty())
            assertEquals(UndoState.UNDONE, actionDao.getActionById("act-external")!!.undoState)
        } finally {
            fakeFilesDir.deleteRecursively()
        }
    }

    @Test
    fun concurrentDoubleTapUndoExecutesDeletesExactlyOnce() = runBlocking {
        val deleteStarted = CompletableDeferred<Unit>()
        val allowFinish = CompletableDeferred<Unit>()
        val writer = FakeNoteFileWriter(deleteStarted = deleteStarted, allowDeleteFinish = allowFinish)
        val reminders = FakeReminderExecutor()
        val fieldDao = InMemoryFieldFlowDao()
        val actionDao = InMemoryCaptureActionDao()
        val engine = CaptureRoutingEngine(StubOfflineAi(), fixedClock)
        val orchestrator = CaptureActionOrchestrator(engine, writer, reminders, fieldDao, actionDao)

        val result = orchestrator.processAndExecute(
            "Architecture decision log for streaming storage writes without heap spikes.",
            CaptureSettings()
        ).getOrThrow()

        val firstUndo = async { orchestrator.undoAction(result.actionId) }
        deleteStarted.await()

        // Second tap arrives while first Undo is in UNDOING state
        val secondUndoResult = orchestrator.undoAction(result.actionId)
        assertFalse(secondUndoResult)

        allowFinish.complete(Unit)
        assertTrue(firstUndo.await())
        assertEquals(1, writer.deleted.size)
        assertEquals(UndoState.UNDONE, actionDao.getActionById(result.actionId)!!.undoState)
    }

    @Test
    fun resumeInterruptedUndosCompletesUndoingActionAfterSimulatedCrash() = runBlocking {
        val writer = FakeNoteFileWriter()
        val reminders = FakeReminderExecutor()
        val fieldDao = InMemoryFieldFlowDao()
        val actionDao = InMemoryCaptureActionDao()
        val engine = CaptureRoutingEngine(StubOfflineAi(), fixedClock)
        val orchestrator = CaptureActionOrchestrator(engine, writer, reminders, fieldDao, actionDao)

        // Simulate a row left in UNDOING state after process death
        actionDao.upsertAction(
            CaptureActionEntity(
                id = "act-crashed",
                recordingId = "rec-crashed",
                routeType = "HYBRID",
                cleanedTranscript = "Remind me to ship tomorrow",
                summaryText = "Added 1 Reminder | Saved 'ship.md'",
                reminderCount = 1,
                reminderTitles = "Ship tomorrow",
                calendarEventIdsCsv = "501",
                reminderWorkIdsCsv = "work-crash",
                savedFileUri = "content://fake/ship.md",
                savedFileName = "ship.md",
                localFilePath = "/tmp/ship.md",
                markdownBody = "# Ship",
                createdAtEpochMs = 1700000000000L,
                isUndone = false,
                savedAudioUri = "content://fake/recordings/clip.m4a",
                localAudioPath = "/tmp/Dictator/Recordings/clip.m4a",
                audioOwnedByAction = true,
                undoState = UndoState.UNDOING
            )
        )

        val resumed = orchestrator.resumeInterruptedUndos()
        assertEquals(1, resumed)
        assertEquals(listOf(501L), reminders.undoneEvents)
        assertEquals(listOf("work-crash"), reminders.undoneWorks)
        assertEquals(listOf("content://fake/ship.md"), writer.deleted)
        assertEquals(listOf("/tmp/Dictator/Recordings/clip.m4a"), writer.deletedAudio)
        assertEquals(UndoState.UNDONE, actionDao.getActionById("act-crashed")!!.undoState)
    }

    @Test
    fun processAndExecutePropagatesSafWarningAndCalendarOptOut() = runBlocking {
        val writer = FakeNoteFileWriter(safWarning = SafNoteWriter.SAF_FALLBACK_WARNING)
        val reminders = FakeReminderExecutor()
        val fieldDao = InMemoryFieldFlowDao()
        val actionDao = InMemoryCaptureActionDao()
        val engine = CaptureRoutingEngine(StubOfflineAi(), fixedClock)
        val orchestrator = CaptureActionOrchestrator(engine, writer, reminders, fieldDao, actionDao)

        val result = orchestrator.processAndExecute(
            rawTranscript = "Detailed project planning notes for next week. Remind me to send the budget tomorrow at 9am.",
            settings = CaptureSettings(
                saveTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADictator",
                defaultCalendarId = null,
                calendarSyncEnabled = false
            )
        ).getOrThrow()

        assertEquals(SafNoteWriter.SAF_FALLBACK_WARNING, result.safFallbackWarning)
        assertEquals(listOf(false), reminders.calendarSyncFlags)
    }
}
