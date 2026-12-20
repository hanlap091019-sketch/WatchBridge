package com.watchbridge.app.notify

import android.Manifest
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
import com.watchbridge.app.R
import com.watchbridge.app.ui.MainActivity

/**
 * Emits normal, swipe-dismissible, high-priority notifications (NO ongoing flag)
 * so Huawei Health and Haylou Fun forward the text to the watch.
 */
object WatchNotifier {

    const val CHANNEL_NAV = "watchbridge_nav"
    const val CHANNEL_CALL = "watchbridge_call"

    private const val NAV_NOTIFICATION_ID = 4101
    private const val CALL_NOTIFICATION_ID = 4201

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val navChannel = NotificationChannel(
            CHANNEL_NAV,
            context.getString(R.string.channel_nav_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_nav_desc)
            enableVibration(true)
            setShowBadge(true)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALL,
            context.getString(R.string.channel_call_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_call_desc)
            enableVibration(true)
            setShowBadge(true)
        }

        manager.createNotificationChannel(navChannel)
        manager.createNotificationChannel(callChannel)
    }

    fun hasPostPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun postNav(context: Context, shortLine: String, title: String = "Chỉ đường"): Boolean {
        if (!hasPostPermission(context)) return false
        ensureChannels(context)

        val notification = NotificationCompat.Builder(context, CHANNEL_NAV)
            .setSmallIcon(R.drawable.ic_stat_nav)
            .setContentTitle(title)
            .setContentText(shortLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(shortLine))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            // CATEGORY_MESSAGE helps Huawei Health / Haylou Fun treat this as a pushable message.
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openAppIntent(context, 100))
            .build()

        return emitFresh(context, NAV_NOTIFICATION_ID, notification)
    }

    fun postCall(context: Context, appLabel: String, callerText: String): Boolean {
        if (!hasPostPermission(context)) return false
        ensureChannels(context)

        val title = "Cuộc gọi $appLabel"
        val body = if (callerText.isNotBlank()) "📞 $callerText" else "📞 Có cuộc gọi đến từ $appLabel"

        val notification = NotificationCompat.Builder(context, CHANNEL_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openAppIntent(context, 200))
            .build()

        return emitFresh(context, CALL_NOTIFICATION_ID, notification)
    }

    fun cancelNav(context: Context) {
        NotificationManagerCompat.from(context).cancel(NAV_NOTIFICATION_ID)
    }

    fun cancelCall(context: Context) {
        NotificationManagerCompat.from(context).cancel(CALL_NOTIFICATION_ID)
    }

    fun sendTestNav(context: Context, useText: Boolean = false): Boolean {
        val sample = if (useText) {
            "PHẢI 150m Nguyễn Trãi\nQUAY ĐẦU 50m Lê Lợi"
        } else {
            "→ 150m Nguyễn Trãi\n↓ 50m Lê Lợi"
        }
        return postNav(context, shortLine = sample, title = "Chỉ đường (Thử)")
    }

    fun sendTestCall(context: Context): Boolean {
        return postCall(context, appLabel = "Zalo (Thử)", callerText = "Minh Anh đang gọi")
    }

    private fun emitFresh(
        context: Context,
        notificationId: Int,
        notification: android.app.Notification
    ): Boolean {
        return try {
            val nm = NotificationManagerCompat.from(context)
            // Cancel then repost so watch companion apps reliably detect a brand-new alert.
            nm.cancel(notificationId)
            nm.notify(notificationId, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun openAppIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
