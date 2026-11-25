package com.fieldflow.recording

/**
 * SDD Section 7.3: Canonical Recording States for XJS 5000 Dictaphone.
 *
 * State flow:
 * IDLE -> RECORDING <-> PAUSED -> FINALIZING -> IDLE
 * Any state with unrecoverable failure -> ERROR -> IDLE
 */
enum class RecordingState {
    IDLE,
    RECORDING,
    PAUSED,
    FINALIZING,
    ERROR;

    val isActive: Boolean
        get() = this == RECORDING || this == PAUSED
}

/**
 * Snapshot of current dictaphone capture metrics and parameters.
 */
data class RecordingSnapshot(
    val state: RecordingState = RecordingState.IDLE,
    val activeRecordingId: String? = null,
    val activeFolderId: String = "A",
    val activeScenePreset: String = "VOICE 16k MO",
    val elapsedDurationMs: Long = 0L,
    val amplitudeNormalized: Float = 0f,
    val isLocked: Boolean = false,
    val errorMessage: String? = null
)
