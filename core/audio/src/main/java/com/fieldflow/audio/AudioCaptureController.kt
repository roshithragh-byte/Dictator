package com.fieldflow.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Build
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.log10
import kotlin.math.sqrt

data class CaptureResult(
    val recordingId: String,
    val audioFile: File,
    val durationMs: Long
)

/**
 * Thread-safe circular PCM ring buffer storing the latest [capacity] audio samples.
 */
class CircularPcmRingBuffer(val capacity: Int = AudioCaptureController.SAMPLE_RATE_HZ * 2) {
    private val lock = Any()
    private val buffer = ShortArray(capacity)
    private var writeIndex = 0
    private var isFilled = false

    fun write(samples: ShortArray, count: Int = samples.size) {
        synchronized(lock) {
            val toWrite = minOf(count, samples.size)
            for (i in 0 until toWrite) {
                buffer[writeIndex] = samples[i]
                writeIndex = (writeIndex + 1) % capacity
                if (writeIndex == 0) isFilled = true
            }
        }
    }

    fun drain(): ShortArray {
        synchronized(lock) {
            val total = if (isFilled) capacity else writeIndex
            if (total == 0) return ShortArray(0)
            val out = ShortArray(total)
            if (isFilled) {
                val tail = capacity - writeIndex
                System.arraycopy(buffer, writeIndex, out, 0, tail)
                System.arraycopy(buffer, 0, out, tail, writeIndex)
            } else {
                System.arraycopy(buffer, 0, out, 0, total)
            }
            writeIndex = 0
            isFilled = false
            return out
        }
    }

    val currentSize: Int
        get() = synchronized(lock) { if (isFilled) capacity else writeIndex }

    fun clear() {
        synchronized(lock) {
            writeIndex = 0
            isFilled = false
        }
    }
}

/**
 * S1-4: 16 kHz mono AudioRecord controller with a 2-second circular pre-roll ring buffer
 * and incremental AAC (.m4a) encoding into the injected recordings directory.
 */
class AudioCaptureController(
    private val context: Context,
    private val recordingsDirProvider: (String) -> File = { folderId ->
        val safe = folderId.replace("..", "").replace(Regex("""[^A-Za-z0-9._-]"""), "_").ifBlank { "Capture" }
        File(context.filesDir, "Dictator/Recordings/$safe").apply { mkdirs() }
    }
) {

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT
        private const val PRE_ROLL_SECONDS = 2
        private const val RING_CAPACITY_SAMPLES = SAMPLE_RATE_HZ * PRE_ROLL_SECONDS
        private const val AAC_BITRATE = 32_000
        private const val READ_CHUNK_SAMPLES = 1024
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _amplitudeDb = MutableStateFlow(-60f)
    val amplitudeDb: StateFlow<Float> = _amplitudeDb.asStateFlow()

    // 2-second circular PCM ring buffer
    private val ringBuffer = CircularPcmRingBuffer(RING_CAPACITY_SAMPLES)

    private var audioRecord: AudioRecord? = null
    private var captureJob: Job? = null

    @Volatile
    private var isWritingToFile = false
    @Volatile
    private var isPaused = false
    private var activeRecordingId: String? = null
    private var activeOutputFile: File? = null
    private var recordingStartTimeMs: Long = 0L
    private var totalPausedDurationMs: Long = 0L
    private var pauseStartTimeMs: Long = 0L

    val isRecordingActive: Boolean
        get() = isWritingToFile

    @Volatile
    var activePreset: RecordingPreset = RecordingPreset.VOICE_NOTES
        private set

    fun setPreset(preset: RecordingPreset) {
        if (!isWritingToFile) {
            activePreset = preset
        }
    }

    private var mediaCodec: MediaCodec? = null
    private var mediaMuxer: MediaMuxer? = null
    private var muxerTrackIndex = -1
    private var muxerStarted = false
    private var totalSamplesEncoded = 0L

    var onInterrupted: (() -> Unit)? = null

    /**
     * Optional real-time PCM frame tap (used by API 33+ on-device SpeechRecognizer pipe).
     */
    @Volatile
    var onPcmFrame: ((ShortArray, Int) -> Unit)? = null

    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    private val powerManager by lazy { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            onInterrupted?.invoke()
        }
    }

    /**
     * Arms the 16 kHz AudioRecord stream so the 2-second pre-roll ring buffer stays warm
     * while the floating overlay is active.
     */
    @SuppressLint("MissingPermission")
    fun arm() {
        if (audioRecord != null) return

        val minBufBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE_HZ, CHANNEL_CONFIG, AUDIO_FORMAT)
        val bufferBytes = maxOf(minBufBytes, READ_CHUNK_SAMPLES * 2 * 4)

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE_HZ,
            CHANNEL_CONFIG,
            AUDIO_FORMAT,
            bufferBytes
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return
        }

        audioRecord = recorder
        recorder.startRecording()

        captureJob = scope.launch {
            val chunk = ShortArray(READ_CHUNK_SAMPLES)
            while (isActive) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read > 0) {
                    updateAmplitudeDb(chunk, read)
                    if (isWritingToFile && !isPaused) {
                        encodePcmToAac(chunk, read)
                        onPcmFrame?.invoke(chunk, read)
                    } else if (!isWritingToFile) {
                        ringBuffer.write(chunk, read)
                    }
                }
            }
        }
    }

    /**
     * S1-2: Pre-allocates recording ID and output file before streaming begins.
     * Enables callers to write a Room row before audio bytes hit the disk.
     */
    fun prepareCapture(folderId: String): Pair<String, File> {
        val recId = UUID.randomUUID().toString()
        val folderDir = recordingsDirProvider(folderId).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        val outFile = File(folderDir, "${stamp}_$recId.m4a")
        return Pair(recId, outFile)
    }

    /**
     * Begins writing to a new .m4a file in the injected recordings directory, flushing the 2-second
     * pre-roll buffer first so the opening word is never clipped. Acquires partial wake lock and audio focus.
     */
    @Synchronized
    fun startCapture(
        folderId: String,
        preparedId: String? = null,
        preparedFile: File? = null,
        requestAudioFocus: Boolean = true
    ): String {
        arm()

        val recId = preparedId ?: UUID.randomUUID().toString()
        val outFile = preparedFile ?: run {
            val folderDir = recordingsDirProvider(folderId).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
            File(folderDir, "${stamp}_$recId.m4a")
        }

        acquireWakeLockAndFocus(requestAudioFocus)

        initAacEncoder(outFile)
        val preRoll = ringBuffer.drain()
        if (preRoll.isNotEmpty()) {
            encodePcmToAac(preRoll, preRoll.size)
        }

        activeRecordingId = recId
        activeOutputFile = outFile
        recordingStartTimeMs = System.currentTimeMillis()
        totalPausedDurationMs = 0L
        pauseStartTimeMs = 0L
        isPaused = false
        isWritingToFile = true
        return recId
    }

    /**
     * Pauses writing encoded samples to the audio file without closing the active file or releasing hardware.
     */
    @Synchronized
    fun pauseCapture() {
        if (!isWritingToFile || isPaused) return
        isPaused = true
        pauseStartTimeMs = System.currentTimeMillis()
    }

    /**
     * Resumes writing encoded samples to the existing audio file.
     */
    @Synchronized
    fun resumeCapture() {
        if (!isWritingToFile || !isPaused) return
        if (pauseStartTimeMs > 0L) {
            totalPausedDurationMs += (System.currentTimeMillis() - pauseStartTimeMs)
            pauseStartTimeMs = 0L
        }
        isPaused = false
    }

    /**
     * Returns effective recorded duration in milliseconds, excluding pauses.
     */
    fun getEffectiveDurationMs(): Long {
        if (!isWritingToFile || recordingStartTimeMs == 0L) return 0L
        val currentPause = if (isPaused && pauseStartTimeMs > 0L) System.currentTimeMillis() - pauseStartTimeMs else 0L
        val gross = System.currentTimeMillis() - recordingStartTimeMs
        return (gross - totalPausedDurationMs - currentPause).coerceAtLeast(0L)
    }

    @Synchronized
    fun stopCapture(): CaptureResult? {
        if (!isWritingToFile) return null
        if (isPaused && pauseStartTimeMs > 0L) {
            totalPausedDurationMs += (System.currentTimeMillis() - pauseStartTimeMs)
            pauseStartTimeMs = 0L
        }
        isWritingToFile = false
        isPaused = false

        val recId = activeRecordingId ?: return null
        val file = activeOutputFile ?: return null
        val grossDuration = System.currentTimeMillis() - recordingStartTimeMs
        val duration = (grossDuration - totalPausedDurationMs).coerceAtLeast(0L)

        finishAacEncoder()
        releaseWakeLockAndFocus()

        activeRecordingId = null
        activeOutputFile = null
        return CaptureResult(recId, file, duration)
    }

    fun release() {
        stopCapture()
        captureJob?.cancel()
        audioRecord?.apply {
            runCatching { stop() }
            runCatching { release() }
        }
        audioRecord = null
        releaseWakeLockAndFocus()
        ringBuffer.clear()
        scope.cancel()
    }

    private fun acquireWakeLockAndFocus(requestAudioFocus: Boolean = true) {
        runCatching {
            wakeLock = powerManager?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FieldFlow:AudioCapture")?.apply {
                setReferenceCounted(false)
                acquire(60 * 60 * 1000L) // 1 hour max
            }
        }

        if (!requestAudioFocus) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                audioFocusRequest = req
                audioManager?.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                audioManager?.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                )
            }
        }
    }

    private fun releaseWakeLockAndFocus() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
            wakeLock = null
        }

        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { audioManager?.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                audioManager?.abandonAudioFocus(focusChangeListener)
            }
        }
    }

    private fun initAacEncoder(outFile: File) {
        val channelCount = if (activePreset.isStereo) 2 else 1
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, activePreset.sampleRateHz, channelCount).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, activePreset.bitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, READ_CHUNK_SAMPLES * 4)
        }
        mediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
            configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            start()
        }
        mediaMuxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        muxerTrackIndex = -1
        muxerStarted = false
        totalSamplesEncoded = 0L
    }

    private fun encodePcmToAac(samples: ShortArray, count: Int) {
        val codec = mediaCodec ?: return
        val byteBuf = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) byteBuf.putShort(samples[i])
        val pcmBytes = byteBuf.array()

        var offset = 0
        while (offset < pcmBytes.size) {
            val inIdx = codec.dequeueInputBuffer(10_000)
            if (inIdx >= 0) {
                val inputBuffer = codec.getInputBuffer(inIdx) ?: break
                inputBuffer.clear()
                val toCopy = minOf(inputBuffer.remaining(), pcmBytes.size - offset)
                inputBuffer.put(pcmBytes, offset, toCopy)
                val ptsUs = (totalSamplesEncoded * 1_000_000L) / SAMPLE_RATE_HZ
                codec.queueInputBuffer(inIdx, 0, toCopy, ptsUs, 0)
                totalSamplesEncoded += (toCopy / 2)
                offset += toCopy
            }
            drainCodecOutput(codec, endOfStream = false)
        }
    }

    private fun finishAacEncoder() {
        val codec = mediaCodec ?: return
        val inIdx = codec.dequeueInputBuffer(10_000)
        if (inIdx >= 0) {
            val ptsUs = (totalSamplesEncoded * 1_000_000L) / SAMPLE_RATE_HZ
            codec.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        drainCodecOutput(codec, endOfStream = true)

        runCatching { codec.stop() }
        runCatching { codec.release() }
        mediaCodec = null

        runCatching {
            if (muxerStarted) mediaMuxer?.stop()
            mediaMuxer?.release()
        }
        mediaMuxer = null
        muxerStarted = false
    }

    private fun drainCodecOutput(codec: MediaCodec, endOfStream: Boolean) {
        val bufferInfo = MediaCodec.BufferInfo()
        val muxer = mediaMuxer ?: return
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (endOfStream) 10_000 else 0)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    if (!muxerStarted) {
                        muxerTrackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                }
                outIdx >= 0 -> {
                    val encoded = codec.getOutputBuffer(outIdx)
                    if (encoded != null && bufferInfo.size > 0 && muxerStarted &&
                        (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                    ) {
                        encoded.position(bufferInfo.offset)
                        encoded.limit(bufferInfo.offset + bufferInfo.size)
                        muxer.writeSampleData(muxerTrackIndex, encoded, bufferInfo)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> if (!endOfStream) break
            }
        }
    }

    private fun updateAmplitudeDb(samples: ShortArray, count: Int) {
        var sum = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sum += s * s
        }
        val rms = sqrt(sum / count)
        val db = if (rms > 1.0) (20.0 * log10(rms / Short.MAX_VALUE)).toFloat() else -60f
        _amplitudeDb.value = db.coerceIn(-60f, 0f)
    }
}
