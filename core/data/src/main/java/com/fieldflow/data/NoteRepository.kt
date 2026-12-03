package com.fieldflow.data

import java.io.File
import java.time.Instant

data class NoteSearchHit(
    val id: String,
    val title: String,
    val folderId: String,
    val text: String,
    val createdAtIso: String
)

class NoteRepository(private val dao: FieldFlowDao) {

    suspend fun searchFts(query: String): List<NoteSearchHit> {
        val sanitized = query.trim().replace("\"", "") + "*"
        return dao.searchRecordingsFts(sanitized).map { rec ->
            val raw = runCatching { File(rec.txtPath).readText() }.getOrDefault("")
            NoteSearchHit(
                id = rec.id,
                title = rec.title,
                folderId = rec.folderId,
                text = raw,
                createdAtIso = Instant.ofEpochMilli(rec.createdAtEpochMs).toString()
            )
        }
    }

    suspend fun getLatestNote(): NoteSearchHit? {
        val rec = dao.getLatestRecording() ?: return null
        val raw = runCatching { File(rec.txtPath).readText() }.getOrDefault("")
        return NoteSearchHit(
            id = rec.id,
            title = rec.title,
            folderId = rec.folderId,
            text = raw,
            createdAtIso = Instant.ofEpochMilli(rec.createdAtEpochMs).toString()
        )
    }

    /**
     * S1-2: Pre-capture persistence — writes initial RecordingEntity to Room before
     * AudioRecord streaming starts. Prevents unreferenced orphan files if process dies.
     */
    suspend fun recordSessionStart(
        recordingId: String,
        folderId: String,
        audioFile: File,
        title: String = "Voice Note"
    ): RecordingEntity {
        val now = System.currentTimeMillis()
        val rec = RecordingEntity(
            id = recordingId,
            folderId = folderId,
            title = title,
            audioPath = audioFile.absolutePath,
            txtPath = "",
            durationMs = 0L,
            createdAtEpochMs = now,
            status = RecordingStatus.RECORDING.name
        )
        dao.upsertRecording(rec)
        return rec
    }

    /**
     * S1-2: Updates recording record when audio capture successfully finalizes.
     */
    suspend fun recordSessionFinalized(
        recordingId: String,
        durationMs: Long
    ) {
        dao.updateRecordingFinalized(recordingId, durationMs, RecordingStatus.QUEUED.name)
    }

    /**
     * S1-2: Atomic status transition.
     */
    suspend fun updateRecordingStatus(recordingId: String, status: RecordingStatus) {
        dao.updateRecordingStatus(recordingId, status.name)
    }

    /**
     * S1-4: Reconciles incomplete sessions upon application or service startup.
     * Recovers recorded M4A files or flags interrupted sessions.
     */
    suspend fun reconcileIncompleteSessions(): List<RecordingEntity> {
        val pending = dao.getRecordingsByStatuses(
            listOf(
                RecordingStatus.CREATED.name,
                RecordingStatus.RECORDING.name,
                RecordingStatus.SLIDE_LOCKED.name,
                RecordingStatus.FINALIZING.name
            )
        )
        val recovered = mutableListOf<RecordingEntity>()
        for (rec in pending) {
            val audio = File(rec.audioPath)
            if (audio.exists() && audio.length() > 1024) {
                // Audio exists with plausible AAC payload — mark QUEUED for background transcription
                dao.updateRecordingStatus(rec.id, RecordingStatus.QUEUED.name)
                recovered.add(rec.copy(status = RecordingStatus.QUEUED.name))
            } else {
                // Incomplete, missing or zero-byte audio — mark INTERRUPTED
                dao.updateRecordingStatus(rec.id, RecordingStatus.INTERRUPTED.name)
                recovered.add(rec.copy(status = RecordingStatus.INTERRUPTED.name))
            }
        }
        return recovered
    }

    suspend fun getLatestRecording(): RecordingEntity? {
        return dao.getLatestRecording()
    }

    suspend fun addTrackMark(
        recordingId: String,
        positionMs: Long,
        label: String? = null
    ): TrackMarkEntity {
        val mark = TrackMarkEntity(
            id = java.util.UUID.randomUUID().toString(),
            recordingId = recordingId,
            positionMs = positionMs,
            label = label
        )
        dao.insertTrackMark(mark)
        return mark
    }

    suspend fun getTrackMarks(recordingId: String): List<TrackMarkEntity> {
        return dao.getTrackMarksForRecording(recordingId)
    }

    suspend fun deleteTrackMark(trackMarkId: String) {
        dao.deleteTrackMarkById(trackMarkId)
    }

    suspend fun saveNamedNote(
        fileName: String,
        content: String,
        targetDir: File,
        audioPath: String = "",
        folderId: String = "A_Voice_Notes"
    ): File {
        val cleanName = if (fileName.endsWith(".txt", ignoreCase = true) || fileName.endsWith(".md", ignoreCase = true)) {
            fileName
        } else {
            "$fileName.txt"
        }
        val folder = DictatorStoragePaths.transcriptsDir(targetDir, folderId)
        val txtFile = File(folder, cleanName)
        txtFile.writeText(content)

        recordSavedNoteMetadata(
            fileName = cleanName,
            savedFilePath = txtFile.absolutePath,
            content = content,
            audioPath = audioPath,
            folderId = folderId
        )
        return txtFile
    }

    /**
     * Persists Room + FTS metadata for a note already written atomically by SafNoteWriter.
     * Prevents duplicate file writes in Dictator/Transcripts/.
     */
    suspend fun recordSavedNoteMetadata(
        fileName: String,
        savedFilePath: String,
        content: String,
        audioPath: String = "",
        folderId: String = "A_Voice_Notes"
    ): String {
        val id = java.util.UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val title = fileName.substringBeforeLast('.')
        dao.upsertRecording(
            RecordingEntity(
                id = id,
                folderId = folderId,
                title = title,
                audioPath = audioPath,
                txtPath = savedFilePath,
                durationMs = 0L,
                createdAtEpochMs = now,
                status = RecordingStatus.TRANSCRIBED.name
            )
        )
        dao.upsertFts(
            RecordingFtsEntity(
                recordingId = id,
                title = title,
                rawText = content,
                structuredText = ""
            )
        )
        return id
    }

    /**
     * Persists an AUDIO_ONLY recording row when speech recognition returned blank text
     * but a non-empty .m4a file was captured and mirrored.
     */
    suspend fun recordAudioOnlyCapture(
        audioFile: File,
        folderId: String = "Capture",
        durationMs: Long = 0L
    ): RecordingEntity {
        val id = java.util.UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val rec = RecordingEntity(
            id = id,
            folderId = folderId,
            title = audioFile.nameWithoutExtension,
            audioPath = audioFile.absolutePath,
            txtPath = "",
            durationMs = durationMs,
            createdAtEpochMs = now,
            status = RecordingStatus.AUDIO_ONLY.name
        )
        dao.upsertRecording(rec)
        return rec
    }

    suspend fun saveStructuredMarkdown(
        recordingId: String,
        templateType: String,
        markdownContent: String
    ): File? {
        val rec = dao.getRecordingById(recordingId) ?: return null
        val txtFile = File(rec.txtPath)
        val mdFile = File(txtFile.parentFile, "${txtFile.nameWithoutExtension}_${templateType.lowercase()}.md")
        mdFile.writeText(markdownContent)

        val now = System.currentTimeMillis()
        dao.upsertStructuredDoc(
            StructuredDocEntity(
                id = "${recordingId}_$templateType",
                recordingId = recordingId,
                templateType = templateType,
                markdownContent = markdownContent,
                mdPath = mdFile.absolutePath,
                updatedAtEpochMs = now
            )
        )
        val raw = runCatching { txtFile.readText() }.getOrDefault("")
        dao.upsertFts(
            RecordingFtsEntity(
                recordingId = recordingId,
                title = rec.title,
                rawText = raw,
                structuredText = markdownContent
            )
        )
        return mdFile
    }
}
