package com.fieldflow.watcher

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.fieldflow.transform.ExtractedReminder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DeviceCalendarInfo(
    val id: Long,
    val displayName: String,
    val accountName: String
)

data class ScheduledRemindersResult(
    val scheduledCount: Int,
    val calendarEventIds: List<Long>,
    val workRequestIds: List<String>
)

interface ReminderExecutor {
    suspend fun scheduleAll(
        reminders: List<ExtractedReminder>,
        preferredCalendarId: Long?,
        calendarSyncEnabled: Boolean = preferredCalendarId != null
    ): ScheduledRemindersResult

    suspend fun undoAll(calendarEventIds: List<Long>, workRequestIds: List<String>)
    suspend fun listWritableCalendars(): List<DeviceCalendarInfo>
}

/**
 * Schedules extracted tasks into Android's native CalendarContract (when WRITE_CALENDAR is granted)
 * AND schedules reliable WorkManager local reminder notifications.
 */
class AndroidReminderScheduler(private val context: Context) : ReminderExecutor {

    override suspend fun listWritableCalendars(): List<DeviceCalendarInfo> = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return@withContext emptyList()
        }
        val calendars = mutableListOf<DeviceCalendarInfo>()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
                arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
                null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val name = cursor.getString(1) ?: "Calendar $id"
                    val account = cursor.getString(2) ?: ""
                    calendars.add(DeviceCalendarInfo(id, name, account))
                }
            }
        }
        calendars
    }

    override suspend fun scheduleAll(
        reminders: List<ExtractedReminder>,
        preferredCalendarId: Long?,
        calendarSyncEnabled: Boolean
    ): ScheduledRemindersResult = withContext(Dispatchers.IO) {
        if (reminders.isEmpty()) {
            return@withContext ScheduledRemindersResult(0, emptyList(), emptyList())
        }

        val hasCalendarWrite =
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
        // Honor explicit "Device Notifications Only" opt-out: never fall back to a writable calendar
        // when calendar sync is disabled or no calendar is explicitly selected.
        val resolvedCalendarId = if (calendarSyncEnabled && preferredCalendarId != null && hasCalendarWrite) {
            preferredCalendarId
        } else {
            null
        }

        val eventIds = mutableListOf<Long>()
        val workIds = mutableListOf<String>()
        val workManager = WorkManager.getInstance(context)
        val nowMs = System.currentTimeMillis()

        for (reminder in reminders) {
            val dueEpochMs = parseDueEpochMs(reminder.dueDatetimeIso)

            // 1. Insert native Android Calendar event + reminder alert if calendar access available
            if (resolvedCalendarId != null) {
                val startMs = dueEpochMs ?: (nowMs + TimeUnit.HOURS.toMillis(1))
                val endMs = startMs + TimeUnit.MINUTES.toMillis(30)
                val eventId = insertCalendarEvent(
                    calendarId = resolvedCalendarId,
                    title = reminder.title,
                    description = buildDescription(reminder),
                    startMs = startMs,
                    endMs = endMs
                )
                if (eventId != null) {
                    eventIds.add(eventId)
                }
            }

            // 2. Schedule local notification via WorkManager (fires at due time or immediately for undated reminders)
            val delayMs = if (dueEpochMs != null) (dueEpochMs - nowMs).coerceAtLeast(1_000L) else 5_000L
            val input = Data.Builder()
                .putString(ReminderNotificationWorker.KEY_TITLE, reminder.title)
                .putString(ReminderNotificationWorker.KEY_NOTES, buildDescription(reminder))
                .putString(ReminderNotificationWorker.KEY_PRIORITY, reminder.priority.wireValue)
                .build()

            val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
                .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                .setInputData(input)
                .addTag("dictator_reminder")
                .build()

            workManager.enqueue(request)
            workIds.add(request.id.toString())
        }

        ScheduledRemindersResult(
            scheduledCount = reminders.size,
            calendarEventIds = eventIds,
            workRequestIds = workIds
        )
    }

    override suspend fun undoAll(calendarEventIds: List<Long>, workRequestIds: List<String>) =
        withContext(Dispatchers.IO) {
            val workManager = WorkManager.getInstance(context)
            for (rawId in workRequestIds) {
                runCatching { workManager.cancelWorkById(UUID.fromString(rawId)) }
            }

            val hasCalendarWrite =
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED
            if (hasCalendarWrite) {
                for (eventId in calendarEventIds) {
                    runCatching {
                        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
                        context.contentResolver.delete(uri, null, null)
                    }
                }
            }
        }

    private fun insertCalendarEvent(
        calendarId: Long,
        title: String,
        description: String,
        startMs: Long,
        endMs: Long
    ): Long? {
        return runCatching {
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DESCRIPTION, description)
                put(CalendarContract.Events.DTSTART, startMs)
                put(CalendarContract.Events.DTEND, endMs)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                put(CalendarContract.Events.HAS_ALARM, 1)
            }
            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: return null
            val eventId = ContentUris.parseId(insertedUri)

            val reminderValues = ContentValues().apply {
                put(CalendarContract.Reminders.EVENT_ID, eventId)
                put(CalendarContract.Reminders.MINUTES, 5)
                put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
            }
            context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminderValues)
            eventId
        }.getOrNull()
    }

    private fun buildDescription(reminder: ExtractedReminder): String {
        val parts = mutableListOf<String>()
        if (reminder.notes.isNotBlank()) parts.add(reminder.notes)
        parts.add("Priority: ${reminder.priority.wireValue}")
        return parts.joinToString("\n")
    }

    private fun parseDueEpochMs(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return runCatching { OffsetDateTime.parse(iso).toInstant().toEpochMilli() }.getOrNull()
            ?: runCatching { Instant.parse(iso).toEpochMilli() }.getOrNull()
            ?: runCatching {
                java.time.LocalDateTime.parse(iso).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }.getOrNull()
    }
}
