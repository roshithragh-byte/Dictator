package com.fieldflow.watcher

import android.Manifest
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.fieldflow.transform.ExtractedReminder
import com.fieldflow.transform.ReminderPriority
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderSchedulerTest {

    class RecordingCalendarProvider : ContentProvider() {
        companion object {
            var insertCount = 0
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor {
            return MatrixCursor(
                arrayOf(
                    CalendarContract.Calendars._ID,
                    CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME,
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
                )
            ).apply {
                addRow(arrayOf(42L, "Primary", "user@example.com", CalendarContract.Calendars.CAL_ACCESS_OWNER))
            }
        }

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri {
            insertCount++
            return Uri.withAppendedPath(uri, insertCount.toString())
        }

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }

    @Test
    fun scheduleAll_whenCalendarSyncDisabled_insertsZeroCalendarEventsAndEnqueuesWork() = runBlocking {
        RecordingCalendarProvider.insertCount = 0
        Robolectric.buildContentProvider(RecordingCalendarProvider::class.java)
            .create(CalendarContract.AUTHORITY)
            .get()

        val app = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        shadowOf(app).grantPermissions(
            Manifest.permission.READ_CALENDAR,
            Manifest.permission.WRITE_CALENDAR
        )

        val scheduler = AndroidReminderScheduler(app)
        val reminders = listOf(
            ExtractedReminder(
                title = "Call John",
                dueDatetimeIso = null,
                notes = "Verify opt-out",
                priority = ReminderPriority.HIGH
            )
        )

        val resultWithNullCalendar = scheduler.scheduleAll(
            reminders = reminders,
            preferredCalendarId = null,
            calendarSyncEnabled = false
        )
        val resultWithFlagOff = scheduler.scheduleAll(
            reminders = reminders,
            preferredCalendarId = 42L,
            calendarSyncEnabled = false
        )

        assertEquals(0, RecordingCalendarProvider.insertCount)
        assertTrue(resultWithNullCalendar.calendarEventIds.isEmpty())
        assertEquals(1, resultWithNullCalendar.workRequestIds.size)
        assertTrue(resultWithFlagOff.calendarEventIds.isEmpty())
        assertEquals(1, resultWithFlagOff.workRequestIds.size)
    }

    @Test
    fun reminderNotificationWorker_succeedsWithoutCrashWhenPostNotificationsDeniedOnApi34() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val worker = TestWorkerBuilder<ReminderNotificationWorker>(
            context = app as Context,
            executor = Executors.newSingleThreadExecutor(),
            inputData = workDataOf(
                ReminderNotificationWorker.KEY_TITLE to "Submit report",
                ReminderNotificationWorker.KEY_NOTES to "Priority: high",
                ReminderNotificationWorker.KEY_PRIORITY to "high"
            )
        ).build()

        val result = worker.doWork()
        assertEquals(ListenableWorker.Result.success(), result)
    }
}
