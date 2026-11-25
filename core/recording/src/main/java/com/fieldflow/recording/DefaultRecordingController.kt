package com.fieldflow.recording

import com.fieldflow.audio.AudioCaptureController
import com.fieldflow.data.NoteRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * SDD Section 7.1 & 7.3: Concrete implementation of RecordingController.
 *
 * Coordinates AudioCaptureController hardware capture with NoteRepository Room metadata.
 * Ensures state changes are serialized and atomic.
 */
class DefaultRecordingController(
    private val audioController: AudioCaptureController,
    private val repository: NoteRepository,
    private val onFinalized: ((recordingId: String, audioFile: java.io.File) -> Unit)? = null,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Default)
) : RecordingController {

    private val mutex = Mutex()
    private val _snapshot = MutableStateFlow(RecordingSnapshot())
    override val snapshot: StateFlow<RecordingSnapshot> = _snapshot.asStateFlow()

    private var timerJob: Job? = null

    init {
        // Observe audio amplitude
        scope.launch {
            audioController.amplitudeDb.collect { db ->
                // Map -60dB..0dB to 0.0..1.0 normalized
                val normalized = ((db + 60f) / 60f).coerceIn(0f, 1f)
                _snapshot.value = _snapshot.value.copy(amplitudeNormalized = normalized)
            }
        }

        // Handle hardware focus loss / phone call interrupts
        audioController.onInterrupted = {
            scope.launch {
                pauseRecording()
            }
        }
    }

    override suspend fun startRecording(folderId: String) = mutex.withLock {
        if (_snapshot.value.isLocked) return@withLock
        if (_snapshot.value.state == RecordingState.RECORDING) return@withLock

        if (_snapshot.value.state == RecordingState.PAUSED) {
            resumeInternal()
            return@withLock
        }

        try {
            _snapshot.value = _snapshot.value.copy(
                state = RecordingState.RECORDING,
                activeFolderId = folderId,
                elapsedDurationMs = 0L,
                errorMessage = null
            )

            val (recId, outFile) = audioController.prepareCapture(folderId)
            repository.recordSessionStart(recId, folderId, outFile)
            audioController.startCapture(folderId, recId, outFile)

            _snapshot.value = _snapshot.value.copy(activeRecordingId = recId)
            startTimer()
        } catch (e: Exception) {
            _snapshot.value = _snapshot.value.copy(
                state = RecordingState.ERROR,
                errorMessage = e.message ?: "Failed to start recording"
            )
        }
    }

    override suspend fun pauseRecording() = mutex.withLock {
        if (_snapshot.value.isLocked) return@withLock
        if (_snapshot.value.state != RecordingState.RECORDING) return@withLock

        audioController.pauseCapture()
        stopTimer()
        _snapshot.value = _snapshot.value.copy(state = RecordingState.PAUSED)
    }

    override suspend fun resumeRecording() = mutex.withLock {
        if (_snapshot.value.isLocked) return@withLock
        if (_snapshot.value.state != RecordingState.PAUSED) return@withLock

        resumeInternal()
    }

    private fun resumeInternal() {
        audioController.resumeCapture()
        _snapshot.value = _snapshot.value.copy(state = RecordingState.RECORDING)
        startTimer()
    }

    override suspend fun stopRecording(): String? = mutex.withLock {
        if (_snapshot.value.isLocked) return@withLock null
        if (!_snapshot.value.state.isActive) return@withLock null

        stopTimer()
        _snapshot.value = _snapshot.value.copy(state = RecordingState.FINALIZING)

        val result = audioController.stopCapture()
        val recId = result?.recordingId ?: _snapshot.value.activeRecordingId

        if (result != null) {
            repository.recordSessionFinalized(result.recordingId, result.durationMs)
            onFinalized?.invoke(result.recordingId, result.audioFile)
        }

        _snapshot.value = _snapshot.value.copy(
            state = RecordingState.IDLE,
            activeRecordingId = null,
            elapsedDurationMs = 0L,
            amplitudeNormalized = 0f
        )
        return@withLock recId
    }

    override fun toggleLock() {
        _snapshot.value = _snapshot.value.copy(isLocked = !_snapshot.value.isLocked)
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (isActive) {
                delay(200L)
                val duration = audioController.getEffectiveDurationMs()
                _snapshot.value = _snapshot.value.copy(elapsedDurationMs = duration)
            }
        }
    }

    private fun stopTimer() {
        timerJob?.cancel()
        timerJob = null
    }
}
