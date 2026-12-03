package com.fieldflow.ui.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.fieldflow.data.CaptureSettings
import com.fieldflow.watcher.DeviceCalendarInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAndSyncSettingsScreen(
    settings: CaptureSettings,
    availableCalendars: List<DeviceCalendarInfo>,
    onDirectoryPicked: (Uri) -> Unit,
    onResetDirectory: () -> Unit,
    onFileExtensionChange: (String) -> Unit,
    onCalendarSelected: (Long?, String) -> Unit,
    onAutoCopyChange: (Boolean) -> Unit,
    onRefreshCalendars: () -> Unit,
    onOpenOverlaySetup: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var hasCalendarPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            onDirectoryPicked(uri)
        }
    }

    val calendarPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCalendarPermission = result[Manifest.permission.WRITE_CALENDAR] == true
        if (hasCalendarPermission) {
            onRefreshCalendars()
        }
    }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotificationPermission = granted
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Storage & Sync Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Dedicated App Folder (Recordings + Transcripts)
            Text(
                text = "Dedicated Dictator Folder",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Current folder: ${settings.saveDirectoryLabel}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (settings.saveTreeUri != null) {
                    "All recorded audio is saved in Recordings/ and all transcribed notes in Transcripts/ inside your chosen folder."
                } else {
                    "Default layout: transcribed notes in Documents/Dictator/Transcripts and recorded audio in Recordings/Dictator. Pick a custom folder to keep both subfolders together (e.g. Obsidian vault or Google Drive)."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { folderPickerLauncher.launch(null) }) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text("Choose Folder")
                }
                if (settings.saveTreeUri != null) {
                    OutlinedButton(onClick = onResetDirectory) {
                        Text("Reset Default")
                    }
                }
            }

            // 2. File Extension
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("File format:", style = MaterialTheme.typography.bodyMedium)
                FilterChip(
                    selected = settings.fileExtension == "md",
                    onClick = { onFileExtensionChange("md") },
                    label = { Text("Markdown (.md)") }
                )
                FilterChip(
                    selected = settings.fileExtension == "txt",
                    onClick = { onFileExtensionChange("txt") },
                    label = { Text("Plain Text (.txt)") }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-copy cleaned transcript", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Copies polished text to clipboard immediately after capture.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoCopyTranscript,
                    onCheckedChange = onAutoCopyChange
                )
            }

            HorizontalDivider()

            // 3. Default Native Reminder / Calendar List
            Text(
                text = "Default Reminder Calendar",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Applies to future captures only; existing calendar events stay intact.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                Text(
                    text = "Allow notifications so due reminders alert you on time.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(
                    onClick = {
                        notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                ) {
                    Text("Enable Reminder Notifications")
                }
            }
            if (!hasCalendarPermission) {
                Text(
                    text = "Grant Calendar access to sync spoken reminders directly into your native Android calendar alongside local notifications.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        calendarPermLauncher.launch(
                            arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                        )
                    }
                ) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null)
                    Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                    Text("Grant Calendar Access")
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onCalendarSelected(null, "Device Notifications Only") }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = settings.defaultCalendarId == null,
                        onClick = { onCalendarSelected(null, "Device Notifications Only") }
                    )
                    Text("Device Notifications Only", style = MaterialTheme.typography.bodyMedium)
                }
                availableCalendars.forEach { cal ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCalendarSelected(cal.id, cal.displayName) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = settings.defaultCalendarId == cal.id,
                            onClick = { onCalendarSelected(cal.id, cal.displayName) }
                        )
                        Column {
                            Text(cal.displayName, style = MaterialTheme.typography.bodyMedium)
                            if (cal.accountName.isNotBlank()) {
                                Text(
                                    cal.accountName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // 4. Floating Bubble & Background Capture
            Text(
                text = "Background Bubble & Triggers",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            OutlinedButton(onClick = onOpenOverlaySetup, modifier = Modifier.fillMaxWidth()) {
                Text("Configure Floating Bubble & Permissions")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
