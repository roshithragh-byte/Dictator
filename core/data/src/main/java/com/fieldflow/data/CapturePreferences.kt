package com.fieldflow.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CaptureSettings(
    val saveTreeUri: String? = null,
    val saveDirectoryLabel: String = "Documents/Dictator",
    val fileExtension: String = "md",
    val defaultCalendarId: Long? = null,
    val defaultCalendarName: String = "Device Notifications Only",
    val autoCopyTranscript: Boolean = true
)

class CapturePreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSnapshot())
    val settings: StateFlow<CaptureSettings> = _settings.asStateFlow()

    private fun readSnapshot(): CaptureSettings {
        val rawCalId = prefs.getLong(KEY_CALENDAR_ID, -1L)
        return CaptureSettings(
            saveTreeUri = prefs.getString(KEY_SAVE_TREE_URI, null),
            saveDirectoryLabel = prefs.getString(KEY_SAVE_DIR_LABEL, "Documents/Dictator") ?: "Documents/Dictator",
            fileExtension = prefs.getString(KEY_FILE_EXT, "md") ?: "md",
            defaultCalendarId = if (rawCalId >= 0L) rawCalId else null,
            defaultCalendarName = prefs.getString(KEY_CALENDAR_NAME, "Device Notifications Only") ?: "Device Notifications Only",
            autoCopyTranscript = prefs.getBoolean(KEY_AUTO_COPY, true)
        )
    }

    fun setSaveDirectory(treeUri: String?, displayLabel: String) {
        prefs.edit()
            .putString(KEY_SAVE_TREE_URI, treeUri)
            .putString(KEY_SAVE_DIR_LABEL, displayLabel)
            .apply()
        _settings.value = readSnapshot()
    }

    fun setFileExtension(ext: String) {
        val normalized = if (ext.equals("txt", ignoreCase = true)) "txt" else "md"
        prefs.edit().putString(KEY_FILE_EXT, normalized).apply()
        _settings.value = readSnapshot()
    }

    fun setDefaultCalendar(calendarId: Long?, calendarName: String) {
        prefs.edit()
            .putLong(KEY_CALENDAR_ID, calendarId ?: -1L)
            .putString(KEY_CALENDAR_NAME, calendarName)
            .apply()
        _settings.value = readSnapshot()
    }

    fun setAutoCopyTranscript(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_COPY, enabled).apply()
        _settings.value = readSnapshot()
    }

    companion object {
        private const val PREFS_NAME = "dictator_capture_prefs"
        private const val KEY_SAVE_TREE_URI = "save_tree_uri"
        private const val KEY_SAVE_DIR_LABEL = "save_dir_label"
        private const val KEY_FILE_EXT = "file_extension"
        private const val KEY_CALENDAR_ID = "default_calendar_id"
        private const val KEY_CALENDAR_NAME = "default_calendar_name"
        private const val KEY_AUTO_COPY = "auto_copy_transcript"
    }
}
