package com.fieldflow.stt

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fieldflow.audio.SileroVadSegmenter
import com.fieldflow.data.CapturePreferences
import com.fieldflow.data.DictatorStoragePaths
import com.fieldflow.data.FieldFlowDao
import com.fieldflow.data.FieldFlowDatabase
import com.fieldflow.data.RecordingEntity
import com.fieldflow.data.RecordingFtsEntity
import com.fieldflow.data.RecordingStatus
import com.fieldflow.data.TranscriptSegmentEntity
import com.fieldflow.watcher.AtomicTranscriptFileWatcher
import com.fieldflow.watcher.ClipboardHelper
import com.fieldflow.watcher.NoteFileWriter
import com.fieldflow.watcher.SafNoteWriter
import java.io.File
import java.nio.ByteOrder

internal data class PreflightOutcome(
    val canonicalAudioPath: String,
    val preservedFolderId: String,
    val shouldProceedWithTranscription: Boolean
)

/**
 * Pure, testable preflight coordinator for [TranscriptionWorker]:
 * - Mirrors the audio file at most once (idempotent on WorkManager retries).
 * - Fails closed into [RecordingStatus.PENDING_MODEL] when the offline Whisper model
 *   is missing or fails to load, writing zero placeholder text to `.txt` or FTS.
 */
internal object TranscriptionPreflight {
    private const val TAG = "DictatorStt"

    suspend fun prepareAndCheckModel(
        recordingId: String,
        folderId: String,
        audioFile: File,
        saveTreeUri: String?,
        modelAvailable: Boolean,
        dao: FieldFlowDao,
        noteWriter: NoteFileWriter
    ): PreflightOutcome {
        val existing = dao.getRecordingById(recordingId)
        val preservedFolderId = existing?.folderId?.ifBlank { folderId } ?: folderId
        val sessionStem = audioFile.nameWithoutExtension

        val alreadyMirrored = existing != null &&
            existing.audioPath.isNotBlank() &&
            File(existing.audioPath).exists() &&
            (existing.status == RecordingStatus.PENDING_MODEL.name || existing.status == RecordingStatus.TRANSCRIBED.name)

        val canonicalAudioPath = if (alreadyMirrored) {
            existing!!.audioPath
        } else {
            runCatching {
                noteWriter.mirrorAudioRecording(
                    sourceAudioFile = audioFile,
                    treeUriString = saveTreeUri
                )?.localFilePath
            }.getOrNull() ?: audioFile.absolutePath
        }

        if (!modelAvailable) {
            runCatching { Log.w(TAG, "Offline Whisper model unavailable for $recordingId; marking PENDING_MODEL") }
            dao.upsertRecording(
                RecordingEntity(
                    id = recordingId,
                    folderId = preservedFolderId,
                    title = existing?.title?.ifBlank { sessionStem } ?: sessionStem,
                    audioPath = canonicalAudioPath,
                    txtPath = "",
                    durationMs = existing?.durationMs ?: 0L,
                    createdAtEpochMs = existing?.createdAtEpochMs ?: System.currentTimeMillis(),
                    status = RecordingStatus.PENDING_MODEL.name
                )
            )
            return PreflightOutcome(
                canonicalAudioPath = canonicalAudioPath,
                preservedFolderId = preservedFolderId,
                shouldProceedWithTranscription = false
            )
        }

        return PreflightOutcome(
            canonicalAudioPath = canonicalAudioPath,
            preservedFolderId = preservedFolderId,
            shouldProceedWithTranscription = true
        )
    }
}

/**
 * S2-3: WorkManager CoroutineWorker that decodes recorded .m4a audio -> Silero VAD ->
 * whisper.cpp JNI -> atomic .txt file append -> optional Auto-Copy to Clipboard.
 */
class TranscriptionWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_AUDIO_PATH = "audio_path"
        const val KEY_FOLDER_ID = "folder_id"
        const val KEY_RECORDING_ID = "recording_id"
        const val KEY_AUTO_COPY = "auto_copy"
        const val KEY_MIRROR_PUBLIC = "mirror_public"

        fun enqueue(
            context: Context,
            recordingId: String,
            folderId: String,
            audioFile: File,
            autoCopyToClipboard: Boolean = true,
            mirrorToPublicDocuments: Boolean = true
        ) {
            val data = Data.Builder()
                .putString(KEY_RECORDING_ID, recordingId)
                .putString(KEY_FOLDER_ID, folderId)
                .putString(KEY_AUDIO_PATH, audioFile.absolutePath)
                .putBoolean(KEY_AUTO_COPY, autoCopyToClipboard)
                .putBoolean(KEY_MIRROR_PUBLIC, mirrorToPublicDocuments)
                .build()

            val request = OneTimeWorkRequestBuilder<TranscriptionWorker>()
                .setInputData(data)
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                "transcribe_$recordingId",
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    override suspend fun doWork(): Result {
        val audioPath = inputData.getString(KEY_AUDIO_PATH) ?: return Result.failure()
        val folderId = inputData.getString(KEY_FOLDER_ID) ?: "A_Field_Logs"
        val recordingId = inputData.getString(KEY_RECORDING_ID) ?: return Result.failure()
        val autoCopy = inputData.getBoolean(KEY_AUTO_COPY, true)
        val mirrorPublic = inputData.getBoolean(KEY_MIRROR_PUBLIC, true)

        val audioFile = File(audioPath)
        if (!audioFile.exists()) return Result.failure()

        val prefs = CapturePreferences(applicationContext)
        val noteWriter = SafNoteWriter(applicationContext)
        val dao = FieldFlowDatabase.getInstance(applicationContext).dao()
        val modelFile = File(applicationContext.filesDir, "models/ggml-base.en-q5_1.bin")
        val stt = WhisperSttEngine()
        val modelLoaded = modelFile.exists() && stt.loadModel(modelFile.absolutePath).isSuccess

        val preflight = TranscriptionPreflight.prepareAndCheckModel(
            recordingId = recordingId,
            folderId = folderId,
            audioFile = audioFile,
            saveTreeUri = prefs.settings.value.saveTreeUri,
            modelAvailable = modelLoaded,
            dao = dao,
            noteWriter = noteWriter
        )

        if (!preflight.shouldProceedWithTranscription) {
            stt.release()
            return Result.success()
        }

        val canonicalAudioPath = preflight.canonicalAudioPath
        val preservedFolderId = preflight.preservedFolderId
        val sessionStem = audioFile.nameWithoutExtension
        val combinedText = StringBuilder()
        val segmentEntities = mutableListOf<TranscriptSegmentEntity>()

        try {
            val pcm16k = decodeM4aToPcm16k(audioFile)
            if (pcm16k.isEmpty()) return Result.success()

            val vad = SileroVadSegmenter().apply {
                loadModel(File(applicationContext.filesDir, "models/silero_vad.onnx"))
            }
            val segments = vad.segment(recordingId, pcm16k)
            vad.release()
            if (segments.isEmpty()) return Result.success()

            val watcher = AtomicTranscriptFileWatcher(applicationContext)
            for ((index, seg) in segments.withIndex()) {
                val text = stt.transcribe(seg.pcmSamples).getOrDefault("").trim()
                if (text.isNotBlank()) {
                    val range = "${formatMs(seg.startMs)} - ${formatMs(seg.endMs)}"
                    watcher.appendSegment(preservedFolderId, sessionStem, range, text, mirrorPublic)
                    if (combinedText.isNotEmpty()) combinedText.append(" ")
                    combinedText.append(text)
                    segmentEntities.add(
                        TranscriptSegmentEntity(
                            id = "${recordingId}_$index",
                            recordingId = recordingId,
                            segmentIndex = index,
                            startMs = seg.startMs,
                            endMs = seg.endMs,
                            rawText = text
                        )
                    )
                }
            }

            val finalTxtPath = File(
                DictatorStoragePaths.transcriptsDir(applicationContext.filesDir, preservedFolderId),
                "$sessionStem.txt"
            ).absolutePath
            val now = System.currentTimeMillis()
            val durationMs = segments.lastOrNull()?.endMs ?: 0L

            dao.upsertRecording(
                RecordingEntity(
                    id = recordingId,
                    folderId = preservedFolderId,
                    title = sessionStem,
                    audioPath = canonicalAudioPath,
                    txtPath = finalTxtPath,
                    durationMs = durationMs,
                    createdAtEpochMs = now,
                    status = RecordingStatus.TRANSCRIBED.name
                )
            )
            if (segmentEntities.isNotEmpty()) {
                dao.insertSegments(segmentEntities)
            }
            dao.upsertFts(
                RecordingFtsEntity(
                    recordingId = recordingId,
                    title = sessionStem,
                    rawText = combinedText.toString(),
                    structuredText = ""
                )
            )
        } catch (e: Exception) {
            dao.upsertRecording(
                RecordingEntity(
                    id = recordingId,
                    folderId = preservedFolderId,
                    title = sessionStem,
                    audioPath = canonicalAudioPath,
                    txtPath = "",
                    durationMs = 0L,
                    createdAtEpochMs = System.currentTimeMillis(),
                    status = RecordingStatus.FAILED.name
                )
            )
            return Result.failure()
        } finally {
            // CSO/OOM guardrail: explicitly release whisper.cpp before any downstream work
            stt.release()
        }

        if (autoCopy && combinedText.isNotEmpty()) {
            ClipboardHelper.copyText(applicationContext, sessionStem, combinedText.toString())
        }

        // Overlay -> CaptureActionOrchestrator routing is intentionally deferred to Wave 2 (see TODOS.md)
        // so verified recordings preserve their folderId and are never double-mirrored.
        return Result.success()
    }

    private fun formatMs(ms: Long): String {
        val totalSec = ms / 1000
        val m = totalSec / 60
        val s = totalSec % 60
        return "%02d:%02d".format(m, s)
    }

    private fun decodeM4aToPcm16k(file: File): ShortArray {
        val extractor = MediaExtractor()
        extractor.setDataSource(file.absolutePath)
        var trackIndex = -1
        var inputFormat: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIndex = i
                inputFormat = fmt
                break
            }
        }
        if (trackIndex < 0 || inputFormat == null) {
            extractor.release()
            return ShortArray(0)
        }

        extractor.selectTrack(trackIndex)
        val mime = inputFormat.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(inputFormat, null, null, 0)
        codec.start()

        val outSamples = mutableListOf<Short>()
        val info = MediaCodec.BufferInfo()
        var eos = false

        try {
            while (!eos) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    val buf = codec.getInputBuffer(inIdx)!!
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        codec.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)!!
                    outBuf.position(info.offset)
                    outBuf.limit(info.offset + info.size)
                    val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    while (shortBuf.hasRemaining()) {
                        outSamples.add(shortBuf.get())
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) eos = true
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            extractor.release()
        }
        return outSamples.toShortArray()
    }
}
