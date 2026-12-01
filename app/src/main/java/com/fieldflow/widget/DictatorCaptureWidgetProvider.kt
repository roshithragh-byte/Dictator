package com.fieldflow.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.fieldflow.MainActivity
import com.fieldflow.R

/**
 * Home screen quick-launch widget that opens Dictator straight into active voice capture.
 */
class DictatorCaptureWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (widgetId in appWidgetIds) {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_QUICK_CAPTURE
                putExtra(MainActivity.EXTRA_START_CAPTURE, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                widgetId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.widget_dictator_capture).apply {
                setOnClickPendingIntent(R.id.widget_capture_root, pendingIntent)
            }
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
