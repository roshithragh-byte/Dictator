package com.fieldflow.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FakeFieldFlowDao : FieldFlowDao {
    val recordings = mutableMapOf<String, RecordingEntity>()

    override fun observeAllRecordings(): Flow<List<RecordingEntity>> = flowOf(recordings.values.toList())
    override fun observeRecordingsByFolder(folderId: String): Flow<List<RecordingEntity>> =
        flowOf(recordings.values.filter { it.folderId == folderId })
    override suspend fun getLatestRecording(): RecordingEntity? =
        recordings.values.maxByOrNull { it.createdAtEpochMs }
    override suspend fun getRecordingById(recordingId: String): RecordingEntity? = recordings[recordingId]
    override suspend fun getSegmentsForRecording(recordingId: String): List<TranscriptSegmentEntity> = emptyList()
    override suspend fun getStructuredDocsForRecording(recordingId: String): List<StructuredDocEntity> = emptyList()
    override suspend fun searchRecordingsFts(ftsQuery: String): List<RecordingEntity> = emptyList()

    override suspend fun upsertRecording(recording: RecordingEntity) {
        recordings[recording.id] = recording
    }
    override suspend fun insertSegments(segments: List<TranscriptSegmentEntity>) {}
    override suspend fun upsertStructuredDoc(doc: StructuredDocEntity) {}
    override suspend fun upsertFts(fts: RecordingFtsEntity) {}

    override suspend fun getRecordingsByStatuses(statuses: List<String>): List<RecordingEntity> =
        recordings.values.filter { it.status in statuses }

    override suspend fun updateRecordingStatus(recordingId: String, status: String) {
        val existing = recordings[recordingId]
        if (existing != null) {
            recordings[recordingId] = existing.copy(status = status)
        }
    }

    override suspend fun updateRecordingFinalized(recordingId: String, durationMs: Long, status: String) {
        val existing = recordings[recordingId]
        if (existing != null) {
            recordings[recordingId] = existing.copy(durationMs = durationMs, status = status)
        }
    }

    override suspend fun deleteRecordingById(recordingId: String) {
        recordings.remove(recordingId)
    }

    override suspend fun getTrackMarksForRecording(recordingId: String): List<TrackMarkEntity> = emptyList()
    override suspend fun insertTrackMark(trackMark: TrackMarkEntity) {}
    override suspend fun deleteTrackMarkById(trackMarkId: String) {}
}

class NoteRepositoryReconciliationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeDao: FakeFieldFlowDao
    private lateinit var repository: NoteRepository

    @Before
    fun setup() {
        fakeDao = FakeFieldFlowDao()
        repository = NoteRepository(fakeDao)
    }

    @Test
    fun testPreCapturePersistenceAndFinalization() = runBlocking {
        val audioFile = tempFolder.newFile("test.m4a").apply { writeBytes(ByteArray(2048)) }
        val rec = repository.recordSessionStart("rec-1", "A_Field_Logs", audioFile, "My Note")

        assertEquals("rec-1", rec.id)
        assertEquals(RecordingStatus.RECORDING.name, fakeDao.recordings["rec-1"]?.status)

        repository.recordSessionFinalized("rec-1", 4500L)
        assertEquals(RecordingStatus.QUEUED.name, fakeDao.recordings["rec-1"]?.status)
        assertEquals(4500L, fakeDao.recordings["rec-1"]?.durationMs)
    }

    @Test
    fun testReconcileIncompleteSessions_recoversValidAudioAndMarksEmptyAsInterrupted() = runBlocking {
        // Valid file (> 1024 bytes) that was in RECORDING state when app died
        val validAudio = tempFolder.newFile("valid.m4a").apply { writeBytes(ByteArray(4096)) }
        repository.recordSessionStart("rec-valid", "A_Field_Logs", validAudio)

        // Corrupt/empty file (0 bytes) that was in RECORDING state
        val emptyAudio = tempFolder.newFile("empty.m4a")
        repository.recordSessionStart("rec-empty", "A_Field_Logs", emptyAudio)

        val recovered = repository.reconcileIncompleteSessions()
        assertEquals(2, recovered.size)

        // Valid audio must be transitioned to QUEUED for background transcription
        assertEquals(RecordingStatus.QUEUED.name, fakeDao.recordings["rec-valid"]?.status)
        // Empty audio must be transitioned to INTERRUPTED
        assertEquals(RecordingStatus.INTERRUPTED.name, fakeDao.recordings["rec-empty"]?.status)
    }
}
