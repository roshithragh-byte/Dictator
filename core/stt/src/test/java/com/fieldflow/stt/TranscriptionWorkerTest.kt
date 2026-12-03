package com.fieldflow.stt

import com.fieldflow.data.FieldFlowDao
import com.fieldflow.data.RecordingEntity
import com.fieldflow.data.RecordingFtsEntity
import com.fieldflow.data.RecordingStatus
import com.fieldflow.data.StructuredDocEntity
import com.fieldflow.data.TrackMarkEntity
import com.fieldflow.data.TranscriptSegmentEntity
import com.fieldflow.watcher.NoteFileWriter
import com.fieldflow.watcher.SavedAudioResult
import com.fieldflow.watcher.SavedNoteResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TranscriptionWorkerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private class FakeDao : FieldFlowDao {
        val recordings = mutableMapOf<String, RecordingEntity>()
        val ftsRows = mutableListOf<RecordingFtsEntity>()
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
        override suspend fun upsertFts(fts: RecordingFtsEntity) { ftsRows.add(fts) }
    }

    private class CountingNoteWriter(private val mirrorDir: File) : NoteFileWriter {
        var mirrorCalls = 0
        var writeNoteCalls = 0

        override suspend fun writeNote(
            fileName: String,
            content: String,
            treeUriString: String?,
            folderSubdir: String
        ): SavedNoteResult {
            writeNoteCalls++
            return SavedNoteResult(fileName, "content://fake/$fileName", "/tmp/$fileName")
        }

        override suspend fun mirrorAudioRecording(
            sourceAudioFile: File,
            treeUriString: String?,
            displayName: String
        ): SavedAudioResult {
            mirrorCalls++
            val copied = File(mirrorDir, displayName).apply { writeBytes(sourceAudioFile.readBytes()) }
            return SavedAudioResult(
                fileName = displayName,
                contentUri = "content://fake/audio/$displayName",
                localFilePath = copied.absolutePath
            )
        }

        override suspend fun deleteNote(contentUriString: String, localFilePath: String): Boolean = true
    }

    @Test
    fun prepareAndCheckModel_failsClosedWithPendingModelAndSingleIdempotentMirror() = runBlocking {
        val sourceAudio = tempFolder.newFile("field_note.m4a").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val mirrorDir = tempFolder.newFolder("DictatorRecordings")
        val dao = FakeDao()
        val writer = CountingNoteWriter(mirrorDir)

        // First attempt without Whisper model: mirrors once and marks PENDING_MODEL
        val first = TranscriptionPreflight.prepareAndCheckModel(
            recordingId = "rec-1",
            folderId = "A_Field_Logs",
            audioFile = sourceAudio,
            saveTreeUri = null,
            modelAvailable = false,
            dao = dao,
            noteWriter = writer
        )

        assertFalse(first.shouldProceedWithTranscription)
        assertEquals(1, writer.mirrorCalls)
        assertEquals(0, writer.writeNoteCalls)
        assertTrue(dao.ftsRows.isEmpty())
        val saved = dao.getRecordingById("rec-1")!!
        assertEquals(RecordingStatus.PENDING_MODEL.name, saved.status)
        assertEquals("A_Field_Logs", saved.folderId)
        assertEquals("", saved.txtPath)

        // Retry (e.g., WorkManager retry): must NOT double-mirror audio
        val retry = TranscriptionPreflight.prepareAndCheckModel(
            recordingId = "rec-1",
            folderId = "A_Field_Logs",
            audioFile = sourceAudio,
            saveTreeUri = null,
            modelAvailable = false,
            dao = dao,
            noteWriter = writer
        )

        assertFalse(retry.shouldProceedWithTranscription)
        assertEquals(1, writer.mirrorCalls)
        assertEquals(saved.audioPath, retry.canonicalAudioPath)
    }

    @Test
    fun prepareAndCheckModel_preservesOriginalFolderIdWhenModelIsAvailable() = runBlocking {
        val sourceAudio = tempFolder.newFile("voice_memo.m4a").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        val mirrorDir = tempFolder.newFolder("DictatorRecordings2")
        val dao = FakeDao()
        dao.upsertRecording(
            RecordingEntity(
                id = "rec-2",
                folderId = "B_Code_Ideas",
                title = "Original Title",
                audioPath = sourceAudio.absolutePath,
                txtPath = "",
                durationMs = 4500L,
                createdAtEpochMs = 1700000000000L,
                status = RecordingStatus.PENDING_MODEL.name
            )
        )
        val writer = CountingNoteWriter(mirrorDir)

        val outcome = TranscriptionPreflight.prepareAndCheckModel(
            recordingId = "rec-2",
            folderId = "A_Field_Logs",
            audioFile = sourceAudio,
            saveTreeUri = null,
            modelAvailable = true,
            dao = dao,
            noteWriter = writer
        )

        assertTrue(outcome.shouldProceedWithTranscription)
        assertEquals("B_Code_Ideas", outcome.preservedFolderId)
        assertEquals(0, writer.mirrorCalls)
    }
}
