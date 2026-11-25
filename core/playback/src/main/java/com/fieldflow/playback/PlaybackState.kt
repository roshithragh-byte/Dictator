package com.fieldflow.playback

/**
 * SDD Section 3.1.D: Dictaphone Playback States.
 */
enum class PlaybackState {
    IDLE,
    BUFFERING,
    PLAYING,
    PAUSED,
    STOPPED,
    COMPLETED,
    ERROR
}

/**
 * Represents A-B repeat markers for playback looping.
 */
data class RepeatRange(
    val pointAMs: Long? = null,
    val pointBMs: Long? = null
) {
    val isEnabled: Boolean
        get() = pointAMs != null && pointBMs != null && pointBMs > pointAMs
}

/**
 * Current playback metrics for LCD readout.
 */
data class PlaybackSnapshot(
    val state: PlaybackState = PlaybackState.IDLE,
    val currentRecordingId: String? = null,
    val currentPositionMs: Long = 0L,
    val totalDurationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val repeatRange: RepeatRange = RepeatRange(),
    val errorMessage: String? = null
)
