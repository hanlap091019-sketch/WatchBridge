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
import com.watchbridge.app.service.NavActionReceiver
import com.watchbridge.app.ui.MainActivity

/**
 * Emits normal, swipe-dismissible, high-priority notifications (NO ongoing flag)
 * so Huawei Health and Haylou Fun forward the text to the watch.
 */
object WatchNotifier {

    const val CHANNEL_NAV = "watchbridge_nav_v2"
    const val CHANNEL_CALL = "watchbridge_call_v2"

    private const val LEGACY_CHANNEL_NAV = "watchbridge_nav"
    private const val LEGACY_CHANNEL_CALL = "watchbridge_call"

    private val VIBRATION_PATTERN = longArrayOf(0L, 250L, 100L, 250L)

    private const val NAV_NOTIFICATION_BASE_ID = 4100
    private const val CALL_NOTIFICATION_BASE_ID = 4200
    private const val ID_RING_SIZE = 5

    @Volatile
    private var navSequence = 0

    @Volatile
    private var callSequence = 0

    @Volatile
    private var lastNavNotificationId: Int? = null

    @Volatile
    private var lastCallNotificationId: Int? = null

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        // Clean up legacy v1 channels so System Settings only shows one channel per category.
        manager.deleteNotificationChannel(LEGACY_CHANNEL_NAV)
        manager.deleteNotificationChannel(LEGACY_CHANNEL_CALL)

        val navChannel = NotificationChannel(
            CHANNEL_NAV,
            context.getString(R.string.channel_nav_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_nav_desc)
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
            setShowBadge(true)
        }

        val callChannel = NotificationChannel(
            CHANNEL_CALL,
            context.getString(R.string.channel_call_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.channel_call_desc)
            enableVibration(true)
            vibrationPattern = VIBRATION_PATTERN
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

    /**
     * Returns null when posting to [channelId] is allowed, or a localized reason string if blocked.
     */
    fun diagnosePosting(context: Context, channelId: String): String? {
        if (!hasPostPermission(context)) {
            return context.getString(R.string.diag_missing_post_perm)
        }
        val nmCompat = NotificationManagerCompat.from(context)
        if (!nmCompat.areNotificationsEnabled()) {
            return context.getString(R.string.diag_notifications_disabled)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ensureChannels(context)
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = manager.getNotificationChannel(channelId)
            if (channel != null) {
                if (channel.importance == NotificationManager.IMPORTANCE_NONE) {
                    return context.getString(R.string.diag_channel_disabled, channelId)
                }
                if (channel.importance < NotificationManager.IMPORTANCE_DEFAULT) {
                    return context.getString(R.string.diag_channel_silent, channelId)
                }
                if (!channel.shouldVibrate()) {
                    return context.getString(R.string.diag_channel_no_vibrate, channelId)
                }
            }
        }
        return null
    }

    fun postNav(
        context: Context,
        shortLine: String,
        title: String = context.getString(R.string.notif_nav_title)
    ): Boolean {
        return postNavWithResult(context, shortLine, title) == null
    }

    /**
     * Posts a nav notification. Returns null on success or a localized error message on failure.
     * Never blocks on channel vibration/importance checks so OEM ROM quirks cannot drop alerts.
     */
    fun postNavWithResult(
        context: Context,
        shortLine: String,
        title: String = context.getString(R.string.notif_nav_title)
    ): String? {
        if (!hasPostPermission(context)) {
            return context.getString(R.string.diag_missing_post_perm)
        }
        ensureChannels(context)

        val notification = NotificationCompat.Builder(context, CHANNEL_NAV)
            .setSmallIcon(R.drawable.ic_stat_nav)
            .setContentTitle(title)
            .setContentText(shortLine)
            .setTicker(shortLine)
            .setStyle(NotificationCompat.BigTextStyle().bigText(shortLine))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openAppIntent(context, 100))
            .addAction(
                0,
                context.getString(R.string.action_stop_nav),
                stopNavIntent(context)
            )
            .build()

        val nextId = NAV_NOTIFICATION_BASE_ID + 1 + (navSequence++ % ID_RING_SIZE)
        val prevId = lastNavNotificationId
        val ok = emitFresh(context, nextId, prevId, notification)
        if (ok) {
            lastNavNotificationId = nextId
            return null
        }
        return context.getString(R.string.diag_notify_security_error)
    }

    fun postCall(context: Context, appLabel: String, callerText: String): Boolean {
        if (!hasPostPermission(context)) return false
        ensureChannels(context)

        val title = context.getString(R.string.notif_call_title, appLabel)
        val body = if (callerText.isNotBlank()) {
            "📞 $callerText"
        } else {
            context.getString(R.string.notif_call_fallback_body, appLabel)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_CALL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(title)
            .setContentText(body)
            .setTicker("$title: $body")
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(false)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setWhen(System.currentTimeMillis())
            .setShowWhen(true)
            .setContentIntent(openAppIntent(context, 200))
            .build()

        val nextId = CALL_NOTIFICATION_BASE_ID + 1 + (callSequence++ % ID_RING_SIZE)
        val prevId = lastCallNotificationId
        val ok = emitFresh(context, nextId, prevId, notification)
        if (ok) {
            lastCallNotificationId = nextId
        }
        return ok
    }

    fun cancelNav(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        for (i in 1..ID_RING_SIZE) {
            nm.cancel(NAV_NOTIFICATION_BASE_ID + i)
        }
        lastNavNotificationId = null
    }

    fun cancelCall(context: Context) {
        val nm = NotificationManagerCompat.from(context)
        for (i in 1..ID_RING_SIZE) {
            nm.cancel(CALL_NOTIFICATION_BASE_ID + i)
        }
        lastCallNotificationId = null
    }

    fun sendTestNav(context: Context, useText: Boolean = false): Boolean {
        val isVi = isVietnamese(context)
        val sample = when {
            useText && isVi -> "PHẢI 150m Nguyễn Trãi\nQUAY ĐẦU 50m Lê Lợi"
            useText -> "RIGHT 150m Main St\nU-TURN 50m Broadway"
            isVi -> "→ 150m Nguyễn Trãi\n↓ 50m Lê Lợi"
            else -> "→ 150m Main St\n↓ 50m Broadway"
        }
        return postNav(
            context,
            shortLine = sample,
            title = context.getString(R.string.notif_nav_test_title)
        )
    }

    fun sendTestCall(context: Context): Boolean {
        return postCall(
            context,
            appLabel = context.getString(R.string.notif_test_call_app),
            callerText = context.getString(R.string.notif_test_call_caller)
        )
    }

    fun isVietnamese(context: Context): Boolean {
        val locale = context.resources.configuration.locales[0]
        return locale.language.equals("vi", ignoreCase = true)
    }

    private fun emitFresh(
        context: Context,
        newId: Int,
        previousId: Int?,
        notification: android.app.Notification
    ): Boolean {
        return try {
            val nm = NotificationManagerCompat.from(context)
            // Post with a fresh ID first, then cancel the previous ID so Android / watch
            // companion apps never coalesce cancel+notify on the same notification ID.
            nm.notify(newId, notification)
            if (previousId != null && previousId != newId) {
                nm.cancel(previousId)
            }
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

    private fun stopNavIntent(context: Context): PendingIntent {
        val intent = Intent(context, NavActionReceiver::class.java).apply {
            action = NavActionReceiver.ACTION_STOP_NAVIGATION
        }
        return PendingIntent.getBroadcast(
            context,
            300,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
