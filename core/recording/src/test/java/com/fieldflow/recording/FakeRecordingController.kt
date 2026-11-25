package com.fieldflow.recording

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight test double for RecordingController.
 */
class FakeRecordingController : RecordingController {

    private val _snapshot = MutableStateFlow(RecordingSnapshot())
    override val snapshot: StateFlow<RecordingSnapshot> = _snapshot.asStateFlow()

    override suspend fun startRecording(folderId: String) {
        if (_snapshot.value.isLocked) return
        if (_snapshot.value.state == RecordingState.PAUSED) {
            _snapshot.value = _snapshot.value.copy(state = RecordingState.RECORDING)
            return
        }
        _snapshot.value = _snapshot.value.copy(
            state = RecordingState.RECORDING,
            activeRecordingId = "test-rec-1",
            activeFolderId = folderId,
            elapsedDurationMs = 0L
        )
    }

    override suspend fun pauseRecording() {
        if (_snapshot.value.isLocked) return
        if (_snapshot.value.state == RecordingState.RECORDING) {
            _snapshot.value = _snapshot.value.copy(state = RecordingState.PAUSED)
        }
    }

    override suspend fun resumeRecording() {
        if (_snapshot.value.isLocked) return
        if (_snapshot.value.state == RecordingState.PAUSED) {
            _snapshot.value = _snapshot.value.copy(state = RecordingState.RECORDING)
        }
    }

    override suspend fun stopRecording(): String? {
        if (_snapshot.value.isLocked) return null
        if (!_snapshot.value.state.isActive) return null
        val id = _snapshot.value.activeRecordingId
        _snapshot.value = _snapshot.value.copy(
            state = RecordingState.IDLE,
            activeRecordingId = null,
            elapsedDurationMs = 0L
        )
        return id
    }

    override fun toggleLock() {
        _snapshot.value = _snapshot.value.copy(isLocked = !_snapshot.value.isLocked)
    }

    fun setSimulatedDuration(durationMs: Long) {
        _snapshot.value = _snapshot.value.copy(elapsedDurationMs = durationMs)
    }
}
