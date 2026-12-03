package com.fieldflow.widget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.fieldflow.MainActivity
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

/**
 * Process-local single-use nonce minted exclusively by the non-exported
 * [QuickCaptureTrampolineActivity] and consumed by [MainActivity] so external apps
 * cannot auto-trigger the microphone via MainActivity's exported LAUNCHER entry.
 */
object QuickCaptureNonce {
    private val pendingToken = AtomicReference<String?>(null)

    fun mint(): String {
        val token = UUID.randomUUID().toString()
        pendingToken.set(token)
        return token
    }

    fun consume(token: String?): Boolean {
        if (token.isNullOrBlank()) return false
        return pendingToken.compareAndSet(token, null)
    }

    internal fun clearForTesting() {
        pendingToken.set(null)
    }
}

/**
 * Non-exported (`android:exported="false"`) trampoline invoked solely by
 * [DictatorCaptureWidgetProvider]'s immutable PendingIntent.
 */
class QuickCaptureTrampolineActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val nonce = QuickCaptureNonce.mint()
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_QUICK_CAPTURE
            putExtra(MainActivity.EXTRA_START_CAPTURE, true)
            putExtra(MainActivity.EXTRA_QUICK_CAPTURE_NONCE, nonce)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        startActivity(mainIntent)
        finish()
    }
}
