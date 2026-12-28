// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.lemonn.android.MainActivity
import org.lemonn.android.R
import org.lemonn.android.model.ResultInfo
import java.util.concurrent.atomic.AtomicInteger

data class ActiveNotice(
    val id: Int,
    val title: String,
    val text: String,
)

object ConversionNotifier {
    private const val CHANNEL_ID = "lemonn_conversions"
    private const val WELCOME_NOTIFICATION_ID = 1001
    private val nextId = AtomicInteger(2000)

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Conversions",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Notifies you when a local file conversion finishes."
        }
        nm.createNotificationChannel(channel)
    }

    fun canPost(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun notifyComplete(context: Context, result: ResultInfo) {
        if (!canPost(context)) return
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            0,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = if (result.checkPassed) "${result.outputName} is ready" else "Conversion failed"
        val body = when {
            !result.checkPassed -> result.errorMessage ?: "Please try again."
            result.textPayload != null -> "${result.textPayloadLabel ?: "Result"} ready to copy"
            else -> "${result.formattedSize} · Saved to ${result.savedLocation}"
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(nextId.incrementAndGet(), notification)
        }
    }

    /**
     * Posts a one-time welcome notification for first-time users.
     * Returns true if posted, false if notification permission is not yet granted.
     */
    fun notifyWelcome(context: Context): Boolean {
        if (!canPost(context)) return false
        ensureChannel(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pending = PendingIntent.getActivity(
            context,
            WELCOME_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val title = "Welcome to Lemonn!"
        val body = "Your fast, on-device file converter is ready. Tap to explore the Circle."
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return runCatching {
            NotificationManagerCompat.from(context).notify(WELCOME_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    /** Returns currently posted Lemonn notifications (API 23+, minSdk 26). */
    fun activeNotifications(context: Context): List<ActiveNotice> {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return runCatching {
            nm.activeNotifications.mapNotNull { sbn ->
                val extras = sbn.notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                if (title.isBlank() && text.isBlank()) null
                else ActiveNotice(id = sbn.id, title = title, text = text)
            }
        }.getOrDefault(emptyList())
    }

    /** Clears all Lemonn notifications (conversion & status notifications). */
    fun clearAll(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancelAll()
    }
}
