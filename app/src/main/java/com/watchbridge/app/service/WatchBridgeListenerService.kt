package com.watchbridge.app.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.watchbridge.app.data.Prefs
import com.watchbridge.app.data.SupportedApps
import com.watchbridge.app.logic.NavThrottleEngine
import com.watchbridge.app.notify.WatchNotifier
import com.watchbridge.app.parser.MapsNotificationParser
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class WatchBridgeListenerService : NotificationListenerService() {

    private lateinit var prefs: Prefs
    private val navThrottle = NavThrottleEngine()
    private val handler = Handler(Looper.getMainLooper())

    private data class ActiveCall(
        val key: String,
        val packageName: String,
        val appLabel: String,
        val callerText: String
    )

    private val activeCalls = ConcurrentHashMap<String, ActiveCall>()
    private var isCallLoopRunning = false

    private val callRepeatRunnable = object : Runnable {
        override fun run() {
            if (!prefs.ottEnabled || activeCalls.isEmpty()) {
                isCallLoopRunning = false
                return
            }

            // Double-check against active system notifications in case a removal callback was missed.
            pruneMissingActiveCalls()

            val currentCall = activeCalls.values.firstOrNull()
            if (currentCall == null) {
                isCallLoopRunning = false
                return
            }

            WatchNotifier.postCall(
                context = this@WatchBridgeListenerService,
                appLabel = currentCall.appLabel,
                callerText = currentCall.callerText
            )

            val delayMs = prefs.callRepeatSeconds.coerceAtLeast(2) * 1000L
            handler.postDelayed(this, delayMs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        WatchNotifier.ensureChannels(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        val pkg = statusBarNotification.packageName ?: return

        // Never process our own re-emitted notifications.
        if (pkg == packageName) return

        val notification = statusBarNotification.notification ?: return

        // Skip pure group summary containers for non-Maps apps.
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 &&
            pkg != SupportedApps.GOOGLE_MAPS
        ) return

        when {
            pkg == SupportedApps.GOOGLE_MAPS -> handleGoogleMaps(notification)
            SupportedApps.OTT_CALL_APPS.containsKey(pkg) -> handleOttNotification(statusBarNotification)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        val pkg = statusBarNotification.packageName ?: return

        when {
            pkg == SupportedApps.GOOGLE_MAPS -> {
                navThrottle.reset()
            }
            SupportedApps.OTT_CALL_APPS.containsKey(pkg) -> {
                if (activeCalls.remove(statusBarNotification.key) != null && activeCalls.isEmpty()) {
                    stopCallLoop()
                }
            }
        }
    }

    override fun onDestroy() {
        stopCallLoop()
        super.onDestroy()
    }

    private fun handleGoogleMaps(notification: Notification) {
        if (!prefs.mapsEnabled) return

        // NOTE: Intentionally DO NOT skip FLAG_ONGOING_EVENT because Maps navigation
        // notifications are pinned/ongoing.
        val extras = notification.extras ?: return
        val title = (extras.getCharSequence(Notification.EXTRA_TITLE_BIG)
            ?: extras.getCharSequence(Notification.EXTRA_TITLE))
            ?.toString()?.trim().orEmpty()

        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotBlank() }
            ?.joinToString(" · ")
            .orEmpty()

        val text = listOf(
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            textLines.takeIf { it.isNotBlank() }
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        val subText = listOf(
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString(),
            notification.tickerText?.toString()
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val instruction = MapsNotificationParser.parse(title, text, subText)

        if (instruction == null) {
            prefs.lastMapsDebug = "Bỏ qua (ongoing=$isOngoing): T='$title' | X='$text' | S='$subText'"
            return
        }

        val formatted = instruction.toShortWatchText(useText = prefs.useTextDirections)
        val shouldSend = navThrottle.shouldEmit(
            instruction = instruction,
            distanceThresholdMeters = prefs.distanceThresholdMeters,
            cooldownSeconds = prefs.cooldownSeconds
        )

        prefs.lastMapsDebug = if (shouldSend) {
            "Đã gửi: $formatted\nGốc: T='$title' | X='$text'"
        } else {
            "Chặn spam: $formatted\nGốc: T='$title' | X='$text'"
        }

        if (shouldSend) {
            WatchNotifier.postNav(
                context = this,
                shortLine = formatted
            )
        }
    }

    private fun handleOttNotification(sbn: StatusBarNotification) {
        if (!prefs.ottEnabled) return

        val appLabel = SupportedApps.OTT_CALL_APPS[sbn.packageName] ?: return
        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            ?.toString().orEmpty().trim()

        if (!isIncomingCall(notification, title, text)) {
            return
        }

        val callerText = buildCallerSummary(title, text)
        val isNewCall = !activeCalls.containsKey(sbn.key)
        activeCalls[sbn.key] = ActiveCall(
            key = sbn.key,
            packageName = sbn.packageName,
            appLabel = appLabel,
            callerText = callerText
        )

        if (isNewCall) {
            // Emit immediately on arrival, then repeat every 4 seconds until removed.
            WatchNotifier.postCall(this, appLabel, callerText)
            startCallLoop()
        }
    }

    private fun isIncomingCall(notification: Notification, title: String, text: String): Boolean {
        val combinedLower = "$title $text".lowercase(Locale.ROOT)

        // Filter out missed, ended, or outgoing call notifications.
        if (EXCLUDED_CALL_KEYWORDS.any { combinedLower.contains(it) }) {
            return false
        }

        if (notification.category == Notification.CATEGORY_CALL) {
            return true
        }

        val template = notification.extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        if (template.contains("CallStyle", ignoreCase = true)) {
            return true
        }

        if ((notification.flags and Notification.FLAG_INSISTENT) != 0) {
            return true
        }

        return INCOMING_CALL_KEYWORDS.any { combinedLower.contains(it) }
    }

    private fun buildCallerSummary(title: String, text: String): String {
        return listOf(title, text)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" - ")
            .take(56)
    }

    private fun startCallLoop() {
        if (isCallLoopRunning) return
        isCallLoopRunning = true
        val delayMs = prefs.callRepeatSeconds.coerceAtLeast(2) * 1000L
        handler.postDelayed(callRepeatRunnable, delayMs)
    }

    private fun stopCallLoop() {
        isCallLoopRunning = false
        handler.removeCallbacks(callRepeatRunnable)
        activeCalls.clear()
    }

    private fun pruneMissingActiveCalls() {
        try {
            val activeKeys = activeNotifications?.mapTo(HashSet()) { it.key } ?: return
            activeCalls.keys.retainAll(activeKeys)
        } catch (_: SecurityException) {
            // Keep tracked calls if activeNotifications cannot be queried.
        }
    }

    companion object {
        private val INCOMING_CALL_KEYWORDS = listOf(
            "cuộc gọi đến",
            "cuộc gọi âm thanh",
            "đang gọi",
            "đang đổ chuông",
            "chạm để trả lời",
            "gọi thoại",
            "gọi video",
            "incoming call",
            "audio call",
            "is calling",
            "calling you",
            "voice call",
            "video call",
            "tap to answer",
            "ringing"
        )

        private val EXCLUDED_CALL_KEYWORDS = listOf(
            "cuộc gọi nhỡ",
            "missed call",
            "đã kết thúc",
            "call ended",
            "cuộc gọi đi",
            "outgoing call",
            "từ chối",
            "declined"
        )

        fun isListenerEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val expected = ComponentName(context, WatchBridgeListenerService::class.java).flattenToString()
            return flat.split(":").any { it.equals(expected, ignoreCase = true) }
        }
    }
}
