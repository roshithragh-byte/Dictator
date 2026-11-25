package com.fieldflow.ui.dictaphone

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldflow.audio.AudioCaptureController
import com.fieldflow.data.FieldFlowDatabase
import com.fieldflow.data.NoteRepository
import com.fieldflow.playback.DefaultPlaybackController
import com.fieldflow.playback.PlaybackController
import com.fieldflow.playback.PlaybackSnapshot
import com.fieldflow.playback.PlaybackState
import com.fieldflow.recording.DefaultRecordingController
import com.fieldflow.recording.RecordingController
import com.fieldflow.recording.RecordingSnapshot
import com.fieldflow.recording.RecordingState
import com.fieldflow.stt.TranscriptionWorker
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * SDD Section 3.1.D & 7.1: ViewModel orchestrating Dictaphone capture and playback.
 */
@HiltViewModel
class DictaphoneViewModel @Inject constructor(
    @ApplicationContext context: Context
) : ViewModel() {

    private val database = FieldFlowDatabase.getInstance(context)
    private val repository = NoteRepository(database.dao())
    private val audioController = AudioCaptureController(context)

    val recordingController: RecordingController = DefaultRecordingController(
        audioController = audioController,
        repository = repository,
        onFinalized = { recId, file ->
            // SDD Sprint 6: Background async transcription via WorkManager without blocking dictaphone UI
            TranscriptionWorker.enqueue(
                context = context,
                recordingId = recId,
                folderId = recordingSnapshot.value.activeFolderId,
                audioFile = file,
                autoCopyToClipboard = true
            )
        },
        scope = viewModelScope
    )

    val playbackController: PlaybackController = DefaultPlaybackController(
        context = context,
        scope = viewModelScope
    )

    val recordingSnapshot: StateFlow<RecordingSnapshot> = recordingController.snapshot
    val playbackSnapshot: StateFlow<PlaybackSnapshot> = playbackController.snapshot

    fun onRecPauseToggle() {
        viewModelScope.launch {
            if (playbackSnapshot.value.state == PlaybackState.PLAYING) {
                playbackController.pause()
            }
            when (recordingSnapshot.value.state) {
                RecordingState.RECORDING -> recordingController.pauseRecording()
                RecordingState.PAUSED -> recordingController.resumeRecording()
                RecordingState.IDLE, RecordingState.ERROR -> recordingController.startRecording(recordingSnapshot.value.activeFolderId)
                RecordingState.FINALIZING -> Unit
            }
        }
    }

    fun onStop() {
        viewModelScope.launch {
            if (playbackSnapshot.value.state == PlaybackState.PLAYING) {
                playbackController.stop()
            }
            if (recordingSnapshot.value.state.isActive) {
                recordingController.stopRecording()
            }
        }
    }

    fun toggleHold() {
        recordingController.toggleLock()
    }

    fun onPlayEnter() {
        viewModelScope.launch {
            if (recordingSnapshot.value.state.isActive) return@launch
            when (playbackSnapshot.value.state) {
                PlaybackState.PLAYING -> playbackController.pause()
                PlaybackState.PAUSED, PlaybackState.STOPPED -> playbackController.play()
                PlaybackState.IDLE, PlaybackState.COMPLETED, PlaybackState.ERROR -> {
                    val latest = repository.getLatestRecording()
                    if (latest != null) {
                        playbackController.loadRecording(latest.id, latest.audioPath)
                        playbackController.play()
                    }
                }
                PlaybackState.BUFFERING -> Unit
            }
        }
    }

    fun onRewind() {
        viewModelScope.launch {
            playbackController.stepRewind(3000L)
        }
    }

    fun onFastForward() {
        viewModelScope.launch {
            playbackController.stepFastForward(5000L)
        }
    }

    fun onInsertTrackMark() {
        val recId = recordingSnapshot.value.activeRecordingId ?: playbackSnapshot.value.currentRecordingId ?: return
        val pos = if (recordingSnapshot.value.state.isActive) {
            recordingSnapshot.value.elapsedDurationMs
        } else {
            playbackSnapshot.value.currentPositionMs
        }
        viewModelScope.launch {
            repository.addTrackMark(recId, pos)
        }
    }

    fun nextFolder() {
        if (recordingSnapshot.value.isLocked || recordingSnapshot.value.state.isActive) return
        val current = recordingSnapshot.value.activeFolderId
        val next = when (current) {
            "A" -> "B"
            "B" -> "C"
            "C" -> "D"
            "D" -> "E"
            else -> "A"
        }
        viewModelScope.launch {
            recordingController.startRecording(next)
            recordingController.stopRecording()
        }
    }

    fun nextScenePreset() {
        if (recordingSnapshot.value.isLocked || recordingSnapshot.value.state.isActive) return
        val presets = com.fieldflow.audio.RecordingPreset.values()
        val currentIdx = presets.indexOf(audioController.activePreset)
        val nextPreset = presets[(currentIdx + 1) % presets.size]
        audioController.setPreset(nextPreset)
        // Update snapshot scene readout
        if (recordingController is DefaultRecordingController) {
            // Scene updated
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioController.release()
    }
}
