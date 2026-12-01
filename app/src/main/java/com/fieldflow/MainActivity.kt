package com.fieldflow

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.fieldflow.audio.AudioCaptureController
import com.fieldflow.audio.EnglishSpeechRecorder
import com.fieldflow.ui.NoteEditorScreen
import com.fieldflow.ui.NoteEditorViewModel
import com.fieldflow.ui.PermissionOnboardingScreen
import com.fieldflow.ui.capture.CaptureHomeScreen
import com.fieldflow.ui.capture.CaptureHomeViewModel
import com.fieldflow.ui.dictaphone.DictaphoneViewModel
import com.fieldflow.ui.dictaphone.XjsDictaphoneScreen
import com.fieldflow.ui.settings.StorageAndSyncSettingsScreen
import dagger.hilt.android.AndroidEntryPoint

private enum class AppScreen {
    CAPTURE_HOME,
    HARDWARE_DICTAPHONE,
    NOTE_EDITOR,
    SETTINGS,
    PERMISSIONS
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: NoteEditorViewModel by viewModels()
    private val dictaphoneViewModel: DictaphoneViewModel by viewModels()
    private val captureViewModel: CaptureHomeViewModel by viewModels()

    private val pendingQuickCapture = mutableStateOf(false)

    private val speechRecorder by lazy {
        EnglishSpeechRecorder(
            context = this,
            audioCaptureController = AudioCaptureController(this)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    MainScreen()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val shouldStart = intent.getBooleanExtra(EXTRA_START_CAPTURE, false) ||
            intent.action == ACTION_QUICK_CAPTURE
        if (shouldStart) {
            pendingQuickCapture.value = true
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        speechRecorder.destroy()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun MainScreen() {
        var currentScreen by remember { mutableStateOf(AppScreen.CAPTURE_HOME) }
        var hasMicPermission by remember { mutableStateOf(checkMicPermission()) }
        var startAfterMicGrant by remember { mutableStateOf(false) }

        val micPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            hasMicPermission = granted
            if (granted && startAfterMicGrant) {
                startAfterMicGrant = false
                captureViewModel.startCapture()
            } else if (!granted) {
                startAfterMicGrant = false
                Toast.makeText(
                    this@MainActivity,
                    "Microphone permission is required for voice capture.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val captureUiState by captureViewModel.uiState.collectAsState()
        val recentActions by captureViewModel.recentActions.collectAsState()
        val captureSettings by captureViewModel.settings.collectAsState()

        val dictaphoneSnapshot by dictaphoneViewModel.recordingSnapshot.collectAsState()
        val uiState by viewModel.uiState.collectAsState()

        val isRecording by speechRecorder.isRecording.collectAsState()
        val liveRecordedText by speechRecorder.liveText.collectAsState()

        val quickCaptureRequested by pendingQuickCapture

        LaunchedEffect(quickCaptureRequested) {
            if (quickCaptureRequested) {
                pendingQuickCapture.value = false
                currentScreen = AppScreen.CAPTURE_HOME
                if (checkMicPermission()) {
                    hasMicPermission = true
                    captureViewModel.startCapture()
                } else {
                    startAfterMicGrant = true
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        LaunchedEffect(uiState.statusMessage) {
            uiState.statusMessage?.let {
                Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
            }
        }

        LaunchedEffect(captureUiState.statusMessage) {
            captureUiState.statusMessage?.let {
                Toast.makeText(this@MainActivity, it, Toast.LENGTH_SHORT).show()
                captureViewModel.clearStatusMessage()
            }
        }

        fun ensureMicAndRun(action: () -> Unit) {
            if (hasMicPermission || checkMicPermission()) {
                hasMicPermission = true
                action()
            } else {
                startAfterMicGrant = true
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        when (currentScreen) {
            AppScreen.CAPTURE_HOME -> {
                CaptureHomeScreen(
                    uiState = captureUiState,
                    recentActions = recentActions,
                    saveDirectoryLabel = captureSettings.saveDirectoryLabel,
                    onStartCapture = { ensureMicAndRun { captureViewModel.startCapture() } },
                    onStopCapture = { captureViewModel.stopCaptureAndRoute() },
                    onToggleCapture = {
                        if (captureUiState.isRecording) {
                            captureViewModel.stopCaptureAndRoute()
                        } else {
                            ensureMicAndRun { captureViewModel.startCapture() }
                        }
                    },
                    onUndoAction = { actionId -> captureViewModel.undoAction(actionId) },
                    onDismissConfirmation = { captureViewModel.dismissConfirmation() },
                    onEditCapture = { title, body, recordingId ->
                        viewModel.loadCapturedNote(title, body, recordingId)
                        currentScreen = AppScreen.NOTE_EDITOR
                    },
                    onOpenSettings = {
                        captureViewModel.refreshCalendars()
                        currentScreen = AppScreen.SETTINGS
                    },
                    onOpenHardwareDictaphone = {
                        currentScreen = AppScreen.HARDWARE_DICTAPHONE
                    }
                )
            }

            AppScreen.HARDWARE_DICTAPHONE -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    XjsDictaphoneScreen(
                        snapshot = dictaphoneSnapshot,
                        onRecPauseClick = { dictaphoneViewModel.onRecPauseToggle() },
                        onStopClick = { dictaphoneViewModel.onStop() },
                        onPlayClick = { dictaphoneViewModel.onPlayEnter() },
                        onPreviousClick = {
                            Toast.makeText(this@MainActivity, "PREVIOUS", Toast.LENGTH_SHORT).show()
                        },
                        onNextClick = {
                            Toast.makeText(this@MainActivity, "NEXT", Toast.LENGTH_SHORT).show()
                        },
                        onRewindClick = { dictaphoneViewModel.onRewind() },
                        onFastForwardClick = { dictaphoneViewModel.onFastForward() },
                        onFolderClick = { dictaphoneViewModel.nextFolder() },
                        onMenuClick = {
                            dictaphoneViewModel.nextScenePreset()
                            Toast.makeText(this@MainActivity, "SCENE CHANGED", Toast.LENGTH_SHORT).show()
                        },
                        onTrackMarkClick = {
                            dictaphoneViewModel.onInsertTrackMark()
                            Toast.makeText(this@MainActivity, "T-MARK INSERTED", Toast.LENGTH_SHORT).show()
                        },
                        onEraseClick = {
                            Toast.makeText(this@MainActivity, "ERASE", Toast.LENGTH_SHORT).show()
                        },
                        onHoldToggle = { dictaphoneViewModel.toggleHold() }
                    )

                    SmallFloatingActionButton(
                        onClick = { currentScreen = AppScreen.CAPTURE_HOME },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 40.dp, end = 16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Switch to Capture Home"
                        )
                    }
                }
            }

            AppScreen.SETTINGS -> {
                StorageAndSyncSettingsScreen(
                    settings = captureSettings,
                    availableCalendars = captureUiState.availableCalendars,
                    onDirectoryPicked = { uri -> captureViewModel.onSaveDirectoryPicked(uri) },
                    onResetDirectory = { captureViewModel.resetSaveDirectoryToDefault() },
                    onFileExtensionChange = { ext -> captureViewModel.setFileExtension(ext) },
                    onCalendarSelected = { id, name -> captureViewModel.setDefaultCalendar(id, name) },
                    onAutoCopyChange = { enabled -> captureViewModel.setAutoCopyTranscript(enabled) },
                    onRefreshCalendars = { captureViewModel.refreshCalendars() },
                    onOpenOverlaySetup = { currentScreen = AppScreen.PERMISSIONS },
                    onBack = { currentScreen = AppScreen.CAPTURE_HOME }
                )
            }

            AppScreen.PERMISSIONS -> {
                PermissionOnboardingScreen(
                    onOverlayStarted = {
                        hasMicPermission = checkMicPermission()
                        currentScreen = AppScreen.CAPTURE_HOME
                    }
                )
            }

            AppScreen.NOTE_EDITOR -> {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Note Editor") },
                            navigationIcon = {
                                IconButton(onClick = { currentScreen = AppScreen.CAPTURE_HOME }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back to Capture Home"
                                    )
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            ),
                            actions = {
                                IconButton(onClick = { viewModel.loadRecordingsForFolder(uiState.selectedFolder) }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Reload notes")
                                }
                                IconButton(onClick = { currentScreen = AppScreen.SETTINGS }) {
                                    Icon(Icons.Default.Settings, contentDescription = "Storage & Sync Settings")
                                }
                            }
                        )
                    }
                ) { padding ->
                    Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                        NoteEditorScreen(
                            noteTitle = uiState.noteTitle,
                            initialRawText = uiState.rawText,
                            initialStructuredMarkdown = uiState.structuredMarkdown,
                            searchQuery = uiState.searchQuery,
                            selectedFolder = uiState.selectedFolder,
                            availableFolders = uiState.availableFolders,
                            segments = uiState.segments,
                            isAudioPlaying = uiState.isAudioPlaying,
                            isRecording = isRecording,
                            liveRecordedText = liveRecordedText,
                            onSelectFolder = { folder ->
                                viewModel.selectFolder(folder)
                            },
                            onStartRecording = {
                                ensureMicAndRun { speechRecorder.start() }
                            },
                            onStopRecording = {
                                val finalSpeech = speechRecorder.stop()
                                if (finalSpeech.isNotBlank()) {
                                    viewModel.updateRawText(finalSpeech)
                                }
                            },
                            onSearchQueryChange = { q ->
                                viewModel.onSearchQueryChange(q)
                            },
                            onSaveRawText = { updated ->
                                viewModel.updateRawText(updated)
                            },
                            onSaveNamedNote = { fileName, content ->
                                viewModel.saveNamedNote(
                                    fileName = fileName,
                                    content = content,
                                    audioPath = speechRecorder.lastRecordedAudioFile?.absolutePath ?: ""
                                )
                            },
                            onCopyText = { toCopy ->
                                viewModel.copyToClipboard(toCopy)
                            },
                            onApplyTransform = { template, _ ->
                                viewModel.applyTransform(template)
                            },
                            onPrintNote = { textToPrint ->
                                viewModel.printNote(this@MainActivity, textToPrint)
                            },
                            onSharePdf = { textToShare ->
                                viewModel.exportAndSharePdf(this@MainActivity, textToShare)
                            },
                            onSeekAndPlayAudio = { startMs ->
                                viewModel.playAudioFromSegment(startMs)
                            },
                            onStopAudioPlayback = {
                                viewModel.stopAudioPlayback()
                            }
                        )

                        if (uiState.isTransforming) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
            }
        }
    }

    private fun checkMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        const val ACTION_QUICK_CAPTURE = "com.fieldflow.action.QUICK_CAPTURE"
        const val EXTRA_START_CAPTURE = "com.fieldflow.extra.START_CAPTURE"
    }
}
