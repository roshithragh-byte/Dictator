package com.fieldflow.playback

import kotlinx.coroutines.flow.StateFlow

/**
 * SDD Section 3.1.D & 7.1: Dedicated dictaphone playback contract.
 *
 * Supports Sony ICD-SX712 operations:
 * Play, Pause, Stop, Seek, Rewind, Fast-Forward, Playback Speed (DPC), A-B Repeat.
 */
interface PlaybackController {

    val snapshot: StateFlow<PlaybackSnapshot>

    suspend fun loadRecording(recordingId: String, audioPath: String)

    suspend fun play()

    suspend fun pause()

    suspend fun stop()

    suspend fun seekTo(positionMs: Long)

    suspend fun stepRewind(deltaMs: Long = 3000L)

    suspend fun stepFastForward(deltaMs: Long = 5000L)

    fun setSpeed(speed: Float)

    fun markPointA()

    fun markPointB()

    fun clearRepeat()
}
