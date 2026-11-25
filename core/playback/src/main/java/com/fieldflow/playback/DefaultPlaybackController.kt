package com.fieldflow.playback

import android.content.Context
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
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
import java.io.File

/**
 * SDD Section 3.1.D & 7.1: Concrete PlaybackController backed by Android MediaPlayer.
 *
 * Supports Sony ICD-SX712 operations:
 * - Play / Pause / Stop
 * - Scrubbing / Seeking
 * - Step Rewind (3s) & Step Fast-Forward (5s)
 * - DPC Playback Speed adjustment (0.5x - 2.0x)
 * - A-B Repeat segment looping
 */
class DefaultPlaybackController(
    private val context: Context,
    private val scope: CoroutineScope = CoroutineScope(Dispatchers.Main)
) : PlaybackController {

    private val mutex = Mutex()
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null

    override suspend fun loadRecording(recordingId: String, audioPath: String) = mutex.withLock {
        releasePlayer()

        val file = File(audioPath)
        if (!file.exists()) {
            _snapshot.value = _snapshot.value.copy(
                state = PlaybackState.ERROR,
                errorMessage = "Audio file not found: $audioPath"
            )
            return@withLock
        }

        try {
            val player = MediaPlayer().apply {
                setDataSource(audioPath)
                prepare()
                setOnCompletionListener {
                    _snapshot.value = _snapshot.value.copy(
                        state = PlaybackState.COMPLETED,
                        currentPositionMs = duration.toLong()
                    )
                    stopProgressTracking()
                }
            }

            mediaPlayer = player
            _snapshot.value = PlaybackSnapshot(
                state = PlaybackState.STOPPED,
                currentRecordingId = recordingId,
                currentPositionMs = 0L,
                totalDurationMs = player.duration.toLong(),
                playbackSpeed = _snapshot.value.playbackSpeed,
                repeatRange = RepeatRange()
            )
        } catch (e: Exception) {
            _snapshot.value = _snapshot.value.copy(
                state = PlaybackState.ERROR,
                errorMessage = e.message ?: "Failed to initialize player"
            )
        }
    }

    override suspend fun play() = mutex.withLock {
        val player = mediaPlayer ?: return@withLock
        if (_snapshot.value.state == PlaybackState.PLAYING) return@withLock

        try {
            applySpeedInternal(_snapshot.value.playbackSpeed)
            player.start()
            _snapshot.value = _snapshot.value.copy(state = PlaybackState.PLAYING)
            startProgressTracking()
        } catch (e: Exception) {
            _snapshot.value = _snapshot.value.copy(
                state = PlaybackState.ERROR,
                errorMessage = e.message ?: "Error starting playback"
            )
        }
    }

    override suspend fun pause() = mutex.withLock {
        val player = mediaPlayer ?: return@withLock
        if (_snapshot.value.state != PlaybackState.PLAYING) return@withLock

        player.pause()
        stopProgressTracking()
        _snapshot.value = _snapshot.value.copy(
            state = PlaybackState.PAUSED,
            currentPositionMs = player.currentPosition.toLong()
        )
    }

    override suspend fun stop() = mutex.withLock {
        val player = mediaPlayer ?: return@withLock
        if (player.isPlaying) {
            player.pause()
        }
        player.seekTo(0)
        stopProgressTracking()
        _snapshot.value = _snapshot.value.copy(
            state = PlaybackState.STOPPED,
            currentPositionMs = 0L
        )
    }

    override suspend fun seekTo(positionMs: Long) = mutex.withLock {
        val player = mediaPlayer ?: return@withLock
        val target = positionMs.coerceIn(0L, _snapshot.value.totalDurationMs)
        player.seekTo(target.toInt())
        _snapshot.value = _snapshot.value.copy(currentPositionMs = target)
    }

    override suspend fun stepRewind(deltaMs: Long) = mutex.withLock {
        val player = mediaPlayer ?: return@withLock
        val current = player.currentPosition.toLong()
        val target = (current - deltaMs).coerceAtLeast(0L)
        player.seekTo(target.toInt())
        _snapshot.value = _snapshot.value.copy(currentPositionMs = target)
    }

    override suspend fun stepFastForward(deltaMs: Long) = mutex.withLock {
        val player = mediaPlayer ?: return@withLock
        val current = player.currentPosition.toLong()
        val target = (current + deltaMs).coerceAtMost(_snapshot.value.totalDurationMs)
        player.seekTo(target.toInt())
        _snapshot.value = _snapshot.value.copy(currentPositionMs = target)
    }

    override fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.0f)
        _snapshot.value = _snapshot.value.copy(playbackSpeed = clamped)
        applySpeedInternal(clamped)
    }

    private fun applySpeedInternal(speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            mediaPlayer?.let { player ->
                runCatching {
                    player.playbackParams = PlaybackParams().apply { this.speed = speed }
                }
            }
        }
    }

    override fun markPointA() {
        val currentPos = mediaPlayer?.currentPosition?.toLong() ?: _snapshot.value.currentPositionMs
        val updated = _snapshot.value.repeatRange.copy(pointAMs = currentPos)
        _snapshot.value = _snapshot.value.copy(repeatRange = updated)
    }

    override fun markPointB() {
        val currentPos = mediaPlayer?.currentPosition?.toLong() ?: _snapshot.value.currentPositionMs
        val pointA = _snapshot.value.repeatRange.pointAMs
        if (pointA != null && currentPos > pointA) {
            val updated = _snapshot.value.repeatRange.copy(pointBMs = currentPos)
            _snapshot.value = _snapshot.value.copy(repeatRange = updated)
        }
    }

    override fun clearRepeat() {
        _snapshot.value = _snapshot.value.copy(repeatRange = RepeatRange())
    }

    private fun startProgressTracking() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(150L)
                val player = mediaPlayer ?: break
                if (player.isPlaying) {
                    val pos = player.currentPosition.toLong()
                    val repeat = _snapshot.value.repeatRange

                    // A-B Repeat Loop Check
                    if (repeat.isEnabled && repeat.pointAMs != null && repeat.pointBMs != null) {
                        if (pos >= repeat.pointBMs) {
                            player.seekTo(repeat.pointAMs.toInt())
                            _snapshot.value = _snapshot.value.copy(currentPositionMs = repeat.pointAMs)
                            continue
                        }
                    }

                    _snapshot.value = _snapshot.value.copy(currentPositionMs = pos)
                }
            }
        }
    }

    private fun stopProgressTracking() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun releasePlayer() {
        stopProgressTracking()
        mediaPlayer?.apply {
            runCatching {
                if (isPlaying) stop()
                release()
            }
        }
        mediaPlayer = null
    }
}
