package com.fieldflow.ui.capture

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.fieldflow.audio.EnglishSpeechRecorder
import com.fieldflow.data.CaptureActionDao
import com.fieldflow.data.CaptureActionEntity
import com.fieldflow.data.CapturePreferences
import com.fieldflow.data.CaptureSettings
import com.fieldflow.watcher.CaptureActionOrchestrator
import com.fieldflow.watcher.CaptureExecutionResult
import com.fieldflow.watcher.ClipboardHelper
import com.fieldflow.watcher.DeviceCalendarInfo
import com.fieldflow.watcher.ReminderExecutor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CaptureHomeUiState(
    val isRecording: Boolean = false,
    val isProcessing: Boolean = false,
    val liveTranscript: String = "",
    val waveformLevels: List<Float> = List(WAVEFORM_BAR_COUNT) { 0.08f },
    val pendingConfirmation: CaptureExecutionResult? = null,
    val availableCalendars: List<DeviceCalendarInfo> = emptyList(),
    val statusMessage: String? = null
) {
    companion object {
        const val WAVEFORM_BAR_COUNT = 36
    }
}

@HiltViewModel
class CaptureHomeViewModel @Inject constructor(
    private val captureActionDao: CaptureActionDao,
    private val capturePreferences: CapturePreferences,
    private val orchestrator: CaptureActionOrchestrator,
    private val reminderExecutor: ReminderExecutor,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val speechRecorder = EnglishSpeechRecorder(context = context, audioCaptureController = null)

    private val _uiState = MutableStateFlow(CaptureHomeUiState())
    val uiState: StateFlow<CaptureHomeUiState> = _uiState.asStateFlow()

    val recentActions: StateFlow<List<CaptureActionEntity>> = captureActionDao
        .observeRecentActions(limit = 30)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<CaptureSettings> = capturePreferences.settings

    init {
        viewModelScope.launch {
            speechRecorder.isRecording.collect { recording ->
                _uiState.update { state ->
                    state.copy(
                        isRecording = recording,
                        waveformLevels = if (recording) state.waveformLevels else List(CaptureHomeUiState.WAVEFORM_BAR_COUNT) { 0.08f }
                    )
                }
            }
        }
        viewModelScope.launch {
            speechRecorder.liveText.collect { text ->
                _uiState.update { it.copy(liveTranscript = text) }
            }
        }
        viewModelScope.launch {
            speechRecorder.amplitudeNormalized.collect { amp ->
                if (_uiState.value.isRecording) {
                    _uiState.update { state ->
                        val next = (state.waveformLevels.drop(1) + amp.coerceIn(0.08f, 1f))
                        state.copy(waveformLevels = next)
                    }
                }
            }
        }
        refreshCalendars()
    }

    fun startCapture() {
        if (_uiState.value.isRecording || _uiState.value.isProcessing) return
        _uiState.update { it.copy(pendingConfirmation = null, statusMessage = null, liveTranscript = "") }
        speechRecorder.start()
    }

    fun stopCaptureAndRoute() {
        if (!_uiState.value.isRecording) return
        val finalTranscript = speechRecorder.stop().trim()
        if (finalTranscript.isBlank()) {
            _uiState.update { it.copy(statusMessage = "No speech detected.") }
            return
        }
        routeTranscript(finalTranscript)
    }

    fun toggleCapture() {
        if (_uiState.value.isRecording) {
            stopCaptureAndRoute()
        } else {
            startCapture()
        }
    }

    fun routeTranscript(rawTranscript: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessing = true, statusMessage = null) }
            val currentSettings = capturePreferences.settings.value
            val result = orchestrator.processAndExecute(
                rawTranscript = rawTranscript,
                settings = currentSettings
            )
            result.onSuccess { execution ->
                if (currentSettings.autoCopyTranscript && execution.decision.cleanedTranscript.isNotBlank()) {
                    ClipboardHelper.copyText(
                        context = context,
                        label = "Dictator Capture",
                        text = execution.decision.cleanedTranscript
                    )
                }
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        liveTranscript = "",
                        pendingConfirmation = execution
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        statusMessage = err.message ?: "Failed to process capture."
                    )
                }
            }
        }
    }

    fun undoAction(actionId: String) {
        viewModelScope.launch {
            val undone = orchestrator.undoAction(actionId)
            _uiState.update { state ->
                val cleared = if (state.pendingConfirmation?.actionId == actionId) null else state.pendingConfirmation
                state.copy(
                    pendingConfirmation = cleared,
                    statusMessage = if (undone) "Action undone." else "Nothing to undo."
                )
            }
        }
    }

    fun dismissConfirmation() {
        _uiState.update { it.copy(pendingConfirmation = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun refreshCalendars() {
        viewModelScope.launch {
            val calendars = reminderExecutor.listWritableCalendars()
            _uiState.update { it.copy(availableCalendars = calendars) }
        }
    }

    fun onSaveDirectoryPicked(treeUri: Uri) {
        val label = runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.substringAfter(':').ifBlank { docId }
        }.getOrDefault("Custom Folder")
        capturePreferences.setSaveDirectory(treeUri.toString(), label)
        _uiState.update { it.copy(statusMessage = "Save directory updated to $label") }
    }

    fun resetSaveDirectoryToDefault() {
        capturePreferences.setSaveDirectory(null, "Documents/Dictator")
        _uiState.update { it.copy(statusMessage = "Reset save folder to Documents/Dictator") }
    }

    fun setFileExtension(ext: String) {
        capturePreferences.setFileExtension(ext)
    }

    fun setDefaultCalendar(calendarId: Long?, calendarName: String) {
        capturePreferences.setDefaultCalendar(calendarId, calendarName)
    }

    fun setAutoCopyTranscript(enabled: Boolean) {
        capturePreferences.setAutoCopyTranscript(enabled)
    }

    override fun onCleared() {
        super.onCleared()
        speechRecorder.destroy()
    }
}
