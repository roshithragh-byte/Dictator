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
import com.fieldflow.transform.CaptureRoutingEngine
import com.fieldflow.transform.ExtractedReminder
import com.fieldflow.transform.LocalAiClient
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

class CaptureActionOrchestratorTest {

    private val fixedClock: Clock = Clock.fixed(
        Instant.parse("2026-12-02T10:00:00Z"),
        ZoneId.of("UTC")
    )

    private class FakeNoteFileWriter : NoteFileWriter {
        val written = mutableMapOf<String, String>()
        val deleted = mutableListOf<String>()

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
                localFilePath = "/tmp/$fileName"
            )
        }

        override suspend fun deleteNote(contentUriString: String, localFilePath: String): Boolean {
            deleted.add(contentUriString)
            return true
        }
    }

    private class FakeReminderExecutor : ReminderExecutor {
        val scheduled = mutableListOf<ExtractedReminder>()
        val undoneEvents = mutableListOf<Long>()
        val undoneWorks = mutableListOf<String>()

        override suspend fun scheduleAll(
            reminders: List<ExtractedReminder>,
            preferredCalendarId: Long?
        ): ScheduledRemindersResult {
            scheduled.addAll(reminders)
            return ScheduledRemindersResult(
                scheduledCount = reminders.size,
                calendarEventIds = reminders.indices.map { (100 + it).toLong() },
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
            flowOf(actions.values.filter { !it.isUndone }.sortedByDescending { it.createdAtEpochMs }.take(limit))
        override suspend fun getActionById(id: String): CaptureActionEntity? = actions[id]
        override suspend fun upsertAction(action: CaptureActionEntity) { actions[action.id] = action }
        override suspend fun markUndone(id: String) { actions[id]?.let { actions[id] = it.copy(isUndone = true) } }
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

        val result = orchestrator.processAndExecute(raw, CaptureSettings()).getOrThrow()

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
    }
}
