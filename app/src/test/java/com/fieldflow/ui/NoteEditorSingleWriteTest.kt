package com.fieldflow.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.fieldflow.data.CapturePreferences
import com.fieldflow.data.DictatorStoragePaths
import com.fieldflow.data.FieldFlowDao
import com.fieldflow.data.NoteRepository
import com.fieldflow.data.RecordingEntity
import com.fieldflow.data.RecordingFtsEntity
import com.fieldflow.data.StructuredDocEntity
import com.fieldflow.data.TrackMarkEntity
import com.fieldflow.data.TranscriptSegmentEntity
import com.fieldflow.export.DocumentExporter
import com.fieldflow.transform.DocumentTransformer
import com.fieldflow.transform.LocalAiClient
import com.fieldflow.watcher.NoteFileWriter
import com.fieldflow.watcher.SafNoteWriter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NoteEditorSingleWriteTest {

    private class FakeDao(private val failUpsert: Boolean = false) : FieldFlowDao {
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
        override suspend fun upsertRecording(recording: RecordingEntity) {
            if (failUpsert) throw IllegalStateException("Simulated Room write error")
            recordings[recording.id] = recording
        }
        override suspend fun insertSegments(segments: List<TranscriptSegmentEntity>) {}
        override suspend fun upsertStructuredDoc(doc: StructuredDocEntity) {}
        override suspend fun upsertFts(fts: RecordingFtsEntity) {}
    }

    private class StubAi : LocalAiClient {
        override suspend fun isLocalNpuAvailable(): Boolean = false
        override suspend fun generate(prompt: String): Result<String> = Result.failure(RuntimeException("Offline"))
    }

    private class StubExporter : DocumentExporter {
        override fun printDocument(activity: Activity, title: String, markdownContent: String) {}
        override suspend fun exportPdf(context: Context, title: String, markdownContent: String, exportsDir: File?): Uri =
            Uri.EMPTY
        override fun shareFile(context: Context, fileUri: Uri, mimeType: String) {}
        override fun openPlaceInGoogleMaps(context: Context, placeQuery: String) {}
    }

    @Test
    fun saveNamedNoteSync_writesSingleFileWithoutDuplicateSuffix() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transcriptsDir = DictatorStoragePaths.transcriptsDir(context.filesDir, "A_Story_Notes")
        transcriptsDir.listFiles()?.forEach { it.delete() }

        val dao = FakeDao()
        val vm = NoteEditorViewModel(
            repository = NoteRepository(dao),
            dao = dao,
            transformer = DocumentTransformer(StubAi()),
            exporter = StubExporter(),
            noteFileWriter = SafNoteWriter(context) as NoteFileWriter,
            capturePreferences = CapturePreferences(context),
            context = context
        )

        val savedFile = vm.saveNamedNoteSync("chapter-one", "# Chapter One\n\nBody text.").getOrThrow()

        assertEquals("chapter-one.md", savedFile.name)
        assertTrue(savedFile.exists())
        val files = transcriptsDir.listFiles().orEmpty().map { it.name }
        assertEquals(listOf("chapter-one.md"), files)
        assertFalse(files.any { it.contains("_2.") })
        assertEquals(1, dao.recordings.size)
        assertEquals(savedFile.absolutePath, dao.recordings.values.single().txtPath)
    }

    @Test
    fun saveNamedNoteSync_unlinksPrivateFileWhenRoomInsertFails() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val transcriptsDir = DictatorStoragePaths.transcriptsDir(context.filesDir, "A_Story_Notes")
        transcriptsDir.listFiles()?.forEach { it.delete() }

        val dao = FakeDao(failUpsert = true)
        val vm = NoteEditorViewModel(
            repository = NoteRepository(dao),
            dao = dao,
            transformer = DocumentTransformer(StubAi()),
            exporter = StubExporter(),
            noteFileWriter = SafNoteWriter(context) as NoteFileWriter,
            capturePreferences = CapturePreferences(context),
            context = context
        )

        val result = vm.saveNamedNoteSync("orphan-check", "Should be cleaned up")

        assertTrue(result.isFailure)
        val remaining = transcriptsDir.listFiles().orEmpty()
        assertTrue("Private file should be unlinked when Room fails", remaining.isEmpty())
    }
}
