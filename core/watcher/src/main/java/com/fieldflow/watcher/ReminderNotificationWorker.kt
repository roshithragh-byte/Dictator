package com.fieldflow.watcher

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Fires a high-priority local Android reminder notification when a scheduled Dictator reminder is due.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    companion object {
        private const val TAG = "DictatorCapture"
        const val CHANNEL_ID = "dictator_reminders_channel"
        const val KEY_TITLE = "reminder_title"
        const val KEY_NOTES = "reminder_notes"
        const val KEY_PRIORITY = "reminder_priority"
    }

    override fun doWork(): Result {
        val title = inputData.getString(KEY_TITLE)?.takeIf { it.isNotBlank() } ?: return Result.failure()
        val notes = inputData.getString(KEY_NOTES).orEmpty()
        val priority = inputData.getString(KEY_PRIORITY).orEmpty()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Skipping reminder notification: POST_NOTIFICATIONS permission not granted")
            return Result.success()
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return Result.failure()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Dictator Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Scheduled reminders extracted from voice captures"
            }
            manager.createNotificationChannel(channel)
        }

        val notifPriority = when (priority.lowercase()) {
            "high" -> NotificationCompat.PRIORITY_HIGH
            "low" -> NotificationCompat.PRIORITY_LOW
            else -> NotificationCompat.PRIORITY_DEFAULT
        }

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title)
            .setContentText(notes.ifBlank { "Dictator Reminder" })
            .setPriority(notifPriority)
            .setAutoCancel(true)

        if (notes.isNotBlank()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(notes))
        }

        manager.notify(id.hashCode(), builder.build())
        return Result.success()
    }
}
