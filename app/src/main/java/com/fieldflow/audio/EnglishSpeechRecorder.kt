package com.fieldflow.audio

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.sqrt

/**
 * Abstraction over Android [SpeechRecognizer] so [EnglishSpeechRecorder] can be unit-tested
 * deterministically without live binder/mic hardware.
 */
internal interface PcmAudioBridge {
    var onPcmFrame: ((ShortArray, Int) -> Unit)?
    fun startCapture(folderId: String, requestAudioFocus: Boolean)
    fun stopCapture(): File?
    fun release()
}

private class AudioCaptureControllerBridge(
    private val controller: AudioCaptureController
) : PcmAudioBridge {
    override var onPcmFrame: ((ShortArray, Int) -> Unit)?
        get() = controller.onPcmFrame
        set(value) {
            controller.onPcmFrame = value
        }

    override fun startCapture(folderId: String, requestAudioFocus: Boolean) {
        controller.startCapture(folderId = folderId, requestAudioFocus = requestAudioFocus)
    }

    override fun stopCapture(): File? = controller.stopCapture()?.audioFile
    override fun release() = controller.release()
}

internal interface SpeechRecognizerHandle {
    fun setRecognitionListener(listener: RecognitionListener)
    fun startListening(intent: Intent)
    fun stopListening()
    fun destroy()
}

internal interface SpeechRecognizerFactory {
    fun isRecognitionAvailable(context: Context): Boolean
    fun isOnDeviceRecognitionAvailable(context: Context): Boolean
    fun createStandard(context: Context): SpeechRecognizerHandle
    fun createOnDevice(context: Context): SpeechRecognizerHandle
}

private class AndroidSpeechRecognizerHandle(
    private val delegate: SpeechRecognizer
) : SpeechRecognizerHandle {
    override fun setRecognitionListener(listener: RecognitionListener) =
        delegate.setRecognitionListener(listener)

    override fun startListening(intent: Intent) = delegate.startListening(intent)
    override fun stopListening() = delegate.stopListening()
    override fun destroy() = delegate.destroy()
}

internal object DefaultSpeechRecognizerFactory : SpeechRecognizerFactory {
    override fun isRecognitionAvailable(context: Context): Boolean =
        SpeechRecognizer.isRecognitionAvailable(context)

    override fun isOnDeviceRecognitionAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    override fun createStandard(context: Context): SpeechRecognizerHandle =
        AndroidSpeechRecognizerHandle(SpeechRecognizer.createSpeechRecognizer(context))

    override fun createOnDevice(context: Context): SpeechRecognizerHandle {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return AndroidSpeechRecognizerHandle(SpeechRecognizer.createOnDeviceSpeechRecognizer(context))
        }
        return createStandard(context)
    }
}

/**
 * Dedicated English Speech Recognizer & single-mic capture controller.
 *
 * - On Android 13+ (API 33+) when on-device speech recognition is available and not previously
 *   latched unsupported, [AudioCaptureController] owns the single microphone stream, encodes `.m4a`,
 *   and pipes 16 kHz 16-bit mono PCM (paced in ~100ms / 3,200-byte chunks) into
 *   `SpeechRecognizer.createOnDeviceSpeechRecognizer` via `EXTRA_AUDIO_SOURCE`.
 * - A 2-second first-callback stall watchdog (plus immediate `ERROR_AUDIO`/`ERROR_CLIENT` fallback)
 *   tears down the pipe, latches `onDevicePipeSupported = false`, and restarts clean
 *   `SpeechRecognizer`-only mode so devices with broken OEM audio-source pipes never hang.
 * - On API 30-32 (or after pipe fallback), runs `SpeechRecognizer`-only with zero mic contention
 *   and sets [isAudioBackupActive] to `false`.
 * - [stop] awaits up to 400ms for the final `onResults()` callback before destroying the recognizer.
 */
class EnglishSpeechRecorder internal constructor(
    private val context: Context,
    private val audioBridge: PcmAudioBridge? = null,
    private val isPipeSupportedProvider: () -> Boolean = { true },
    private val onPipeUnsupportedDetected: () -> Unit = {},
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val recognizerFactory: SpeechRecognizerFactory = DefaultSpeechRecognizerFactory,
    private val pipeFactory: () -> Array<ParcelFileDescriptor> = { ParcelFileDescriptor.createPipe() },
    private val stallWatchdogMs: Long = DEFAULT_STALL_WATCHDOG_MS,
    private val finalFlushTimeoutMs: Long = DEFAULT_FINAL_FLUSH_TIMEOUT_MS
) {
    constructor(
        context: Context,
        audioCaptureController: AudioCaptureController? = null,
        isPipeSupportedProvider: () -> Boolean = { true },
        onPipeUnsupportedDetected: () -> Unit = {}
    ) : this(
        context = context,
        audioBridge = audioCaptureController?.let { AudioCaptureControllerBridge(it) },
        isPipeSupportedProvider = isPipeSupportedProvider,
        onPipeUnsupportedDetected = onPipeUnsupportedDetected,
        sdkInt = Build.VERSION.SDK_INT,
        recognizerFactory = DefaultSpeechRecognizerFactory
    )

    companion object {
        private const val TAG = "DictatorCapture"
        private const val SAMPLE_RATE_HZ = 16_000
        private const val CHANNEL_COUNT = 1
        // 16,000 samples/s * 2 bytes/sample * 0.1s = 3,200 bytes per 100ms chunk
        private const val PACED_CHUNK_BYTES = 3_200
        private const val PACED_CHUNK_INTERVAL_MS = 100L
        const val DEFAULT_STALL_WATCHDOG_MS = 2_000L
        const val DEFAULT_FINAL_FLUSH_TIMEOUT_MS = 400L
    }

    private var speechRecognizer: SpeechRecognizerHandle? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _liveText = MutableStateFlow("")
    val liveText: StateFlow<String> = _liveText.asStateFlow()

    private val _amplitudeNormalized = MutableStateFlow(0f)
    val amplitudeNormalized: StateFlow<Float> = _amplitudeNormalized.asStateFlow()

    private val _isAudioBackupActive = MutableStateFlow(false)
    val isAudioBackupActive: StateFlow<Boolean> = _isAudioBackupActive.asStateFlow()

    private val accumulatedText = StringBuilder()
    var lastRecordedAudioFile: File? = null
        private set

    @Volatile
    private var usingPipedAudio = false

    @Volatile
    private var receivedFirstPipeCallback = false

    @Volatile
    private var pipeWriteActive = false

    private var pipeReadFd: ParcelFileDescriptor? = null
    private var pipeWriteFd: ParcelFileDescriptor? = null
    private var pipeQueue: LinkedBlockingQueue<ByteArray>? = null
    private var pipeWriterThread: Thread? = null
    private var pendingStopFlush: CompletableDeferred<Unit>? = null

    private val stallWatchdogRunnable = Runnable {
        if (_isRecording.value && usingPipedAudio && !receivedFirstPipeCallback) {
            runCatching {
                Log.w(TAG, "On-device EXTRA_AUDIO_SOURCE stalled for ${stallWatchdogMs}ms; falling back to SpeechRecognizer-only")
            }
            fallbackFromBrokenPipe()
        }
    }

    fun start() {
        if (_isRecording.value) return
        _isRecording.value = true
        accumulatedText.clear()
        _liveText.value = ""
        lastRecordedAudioFile = null
        pendingStopFlush = null
        receivedFirstPipeCallback = false

        val canUseOnDevicePipe = sdkInt >= Build.VERSION_CODES.TIRAMISU &&
            audioBridge != null &&
            isPipeSupportedProvider() &&
            recognizerFactory.isOnDeviceRecognitionAvailable(context)

        if (canUseOnDevicePipe) {
            val startedPipe = startPipedAudioSource()
            if (startedPipe) {
                usingPipedAudio = true
                _isAudioBackupActive.value = true
                mainHandler.post {
                    startRecognizer(useOnDevicePipe = true)
                    mainHandler.postDelayed(stallWatchdogRunnable, stallWatchdogMs)
                }
                return
            }
            // Pipe creation or AudioRecord start failed: degrade gracefully without audio contention
            onPipeUnsupportedDetected()
        }

        usingPipedAudio = false
        _isAudioBackupActive.value = false
        mainHandler.post {
            startRecognizer(useOnDevicePipe = false)
        }
    }

    private fun startPipedAudioSource(): Boolean {
        val controller = audioBridge ?: return false
        return try {
            val fds = pipeFactory()
            val readFd = fds[0]
            val writeFd = fds[1]
            val queue = LinkedBlockingQueue<ByteArray>(64)
            pipeReadFd = readFd
            pipeWriteFd = writeFd
            pipeQueue = queue
            pipeWriteActive = true

            // Accumulate PCM shorts into ~100ms (3,200-byte) little-endian chunks for paced delivery
            val staging = ByteArray(PACED_CHUNK_BYTES)
            var stagingOffset = 0
            controller.onPcmFrame = { samples, count ->
                if (pipeWriteActive && count > 0) {
                    var sumSq = 0.0
                    for (i in 0 until count) {
                        val s = samples[i].toInt()
                        sumSq += s.toDouble() * s.toDouble()
                        staging[stagingOffset++] = (s and 0xFF).toByte()
                        staging[stagingOffset++] = ((s shr 8) and 0xFF).toByte()
                        if (stagingOffset >= PACED_CHUNK_BYTES) {
                            val chunk = staging.copyOf(PACED_CHUNK_BYTES)
                            if (!queue.offer(chunk)) {
                                queue.poll()
                                queue.offer(chunk)
                            }
                            stagingOffset = 0
                        }
                    }
                    if (_isRecording.value) {
                        val rms = sqrt(sumSq / count.coerceAtLeast(1)) / 32768.0
                        _amplitudeNormalized.value = (rms.toFloat() * 5f).coerceIn(0.08f, 1f)
                    }
                }
            }

            pipeWriterThread = thread(start = true, isDaemon = true, name = "DictatorPcmPipeWriter") {
                var nextWriteAtNs = System.nanoTime()
                try {
                    ParcelFileDescriptor.AutoCloseOutputStream(writeFd).use { out ->
                        while (pipeWriteActive || queue.isNotEmpty()) {
                            val chunk = queue.poll(50, TimeUnit.MILLISECONDS) ?: continue
                            val nowNs = System.nanoTime()
                            val sleepMs = (nextWriteAtNs - nowNs) / 1_000_000L
                            if (sleepMs > 0 && pipeWriteActive) {
                                runCatching { Thread.sleep(sleepMs.coerceAtMost(PACED_CHUNK_INTERVAL_MS)) }
                            }
                            out.write(chunk)
                            out.flush()
                            nextWriteAtNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(PACED_CHUNK_INTERVAL_MS)
                        }
                    }
                } catch (_: IOException) {
                    // Reader closed or pipe torn down during stop/fallback
                }
            }

            controller.startCapture(folderId = "Capture", requestAudioFocus = false)
            true
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Failed to initialize piped audio source: ${e.message}") }
            teardownPipe(discardAudio = true)
            false
        }
    }

    private fun startRecognizer(useOnDevicePipe: Boolean) {
        if (!useOnDevicePipe && !recognizerFactory.isRecognitionAvailable(context)) {
            _liveText.value = ""
            return
        }

        runCatching {
            speechRecognizer?.destroy()
            speechRecognizer = if (useOnDevicePipe) {
                recognizerFactory.createOnDevice(context)
            } else {
                recognizerFactory.createStandard(context)
            }.apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        markPipeCallbackReceived()
                    }

                    override fun onBeginningOfSpeech() {
                        markPipeCallbackReceived()
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        markPipeCallbackReceived()
                        if (_isRecording.value) {
                            _amplitudeNormalized.value = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                        }
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}

                    override fun onError(error: Int) {
                        if (!_isRecording.value) {
                            pendingStopFlush?.complete(Unit)
                            return
                        }
                        if (usingPipedAudio && !receivedFirstPipeCallback &&
                            (error == SpeechRecognizer.ERROR_AUDIO || error == SpeechRecognizer.ERROR_CLIENT)
                        ) {
                            runCatching {
                                Log.w(TAG, "On-device pipe rejected with error=$error; falling back to SpeechRecognizer-only")
                            }
                            fallbackFromBrokenPipe()
                            return
                        }
                        if (!usingPipedAudio) {
                            mainHandler.postDelayed({ restartListening() }, 150)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        markPipeCallbackReceived()
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull()?.trim().orEmpty()
                        if (text.isNotBlank()) {
                            if (accumulatedText.isNotEmpty()) accumulatedText.append(" ")
                            accumulatedText.append(text)
                            _liveText.value = accumulatedText.toString()
                        }
                        if (_isRecording.value && !usingPipedAudio) {
                            restartListening()
                        } else if (!_isRecording.value) {
                            pendingStopFlush?.complete(Unit)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        markPipeCallbackReceived()
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val partial = matches?.firstOrNull()?.trim().orEmpty()
                        if (partial.isNotBlank()) {
                            val current = if (accumulatedText.isNotEmpty()) "$accumulatedText $partial" else partial
                            _liveText.value = current
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
            restartListening()
        }.onFailure { err ->
            runCatching { Log.w(TAG, "Recognizer initialization failed: ${err.message}") }
            if (useOnDevicePipe) {
                fallbackFromBrokenPipe()
            }
        }
    }

    private fun markPipeCallbackReceived() {
        if (!receivedFirstPipeCallback) {
            receivedFirstPipeCallback = true
            mainHandler.removeCallbacks(stallWatchdogRunnable)
        }
    }

    private fun fallbackFromBrokenPipe() {
        mainHandler.removeCallbacks(stallWatchdogRunnable)
        if (!usingPipedAudio) return
        usingPipedAudio = false
        _isAudioBackupActive.value = false
        teardownPipe(discardAudio = true)
        onPipeUnsupportedDetected()
        if (_isRecording.value) {
            mainHandler.post {
                startRecognizer(useOnDevicePipe = false)
            }
        }
    }

    private fun restartListening() {
        if (!_isRecording.value) return
        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                if (usingPipedAudio && sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                    pipeReadFd?.let { fd ->
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, fd)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, SAMPLE_RATE_HZ)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, CHANNEL_COUNT)
                        putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
                    }
                }
            }
            speechRecognizer?.startListening(intent)
        }.onFailure {
            if (usingPipedAudio) {
                fallbackFromBrokenPipe()
            }
        }
    }

    private fun teardownPipe(discardAudio: Boolean): File? {
        pipeWriteActive = false
        audioBridge?.onPcmFrame = null
        val capturedFile = runCatching { audioBridge?.stopCapture() }.getOrNull()
        if (discardAudio && capturedFile != null) {
            runCatching { capturedFile.delete() }
        }
        pipeQueue?.clear()
        runCatching { pipeWriteFd?.close() }
        pipeWriteFd = null
        pipeWriterThread?.interrupt()
        runCatching { pipeWriterThread?.join(150) }
        pipeWriterThread = null
        runCatching { pipeReadFd?.close() }
        pipeReadFd = null
        return if (discardAudio) null else capturedFile
    }

    /**
     * Stops recording, signals EOF / `stopListening()`, and awaits up to [finalFlushTimeoutMs] (400ms)
     * for Android's final `onResults()` callback so trailing words are not clipped.
     */
    suspend fun stop(): String {
        mainHandler.removeCallbacks(stallWatchdogRunnable)
        val wasRecording = _isRecording.value
        _isRecording.value = false
        _amplitudeNormalized.value = 0f

        val flushDeferred = CompletableDeferred<Unit>()
        pendingStopFlush = flushDeferred

        if (usingPipedAudio) {
            lastRecordedAudioFile = teardownPipe(discardAudio = false)
            usingPipedAudio = false
        } else {
            lastRecordedAudioFile = null
        }
        _isAudioBackupActive.value = false

        if (wasRecording && speechRecognizer != null) {
            mainHandler.post {
                runCatching { speechRecognizer?.stopListening() }
            }
            withTimeoutOrNull(finalFlushTimeoutMs) {
                flushDeferred.await()
            }
        }

        pendingStopFlush = null
        mainHandler.post {
            runCatching {
                speechRecognizer?.destroy()
                speechRecognizer = null
            }
        }

        return _liveText.value.trim()
    }

    fun destroy() {
        mainHandler.removeCallbacks(stallWatchdogRunnable)
        _isRecording.value = false
        _amplitudeNormalized.value = 0f
        _isAudioBackupActive.value = false
        pendingStopFlush?.complete(Unit)
        pendingStopFlush = null
        if (usingPipedAudio) {
            teardownPipe(discardAudio = false)
            usingPipedAudio = false
        }
        mainHandler.post {
            runCatching {
                speechRecognizer?.destroy()
                speechRecognizer = null
            }
        }
        audioBridge?.release()
    }
}
