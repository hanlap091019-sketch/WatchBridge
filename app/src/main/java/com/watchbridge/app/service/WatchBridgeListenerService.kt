package com.watchbridge.app.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import com.watchbridge.app.R
import com.watchbridge.app.data.Prefs
import com.watchbridge.app.data.SupportedApps
import com.watchbridge.app.logic.NavThrottleEngine
import com.watchbridge.app.notify.WatchNotifier
import com.watchbridge.app.parser.DirectionArrow
import com.watchbridge.app.parser.MapsArrowBitmapClassifier
import com.watchbridge.app.parser.MapsNotificationParser
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class WatchBridgeListenerService : NotificationListenerService() {

    private val prefs: Prefs by lazy { Prefs(this) }
    private val navThrottle = NavThrottleEngine()
    private val handler = Handler(Looper.getMainLooper())

    private data class ActiveCall(
        val key: String,
        val packageName: String,
        val appLabel: String,
        val callerText: String,
        val startedAtMs: Long = System.currentTimeMillis()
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

            // Safety cap: stop repeating any call older than 60s so a missed removal never spams forever.
            val now = System.currentTimeMillis()
            activeCalls.entries.removeIf { now - it.value.startedAtMs > MAX_CALL_REPEAT_DURATION_MS }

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
        WatchNotifier.ensureChannels(this)
        instanceRef = WeakReference(this)
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        isConnected = true
        instanceRef = WeakReference(this)
        connectionListener?.invoke(true)
        WatchNotifier.ensureChannels(this)
        scanActiveMapsNotifications(forceEmit = false, reportIfMissing = false)
    }

    override fun onListenerDisconnected() {
        isConnected = false
        connectionListener?.invoke(false)
        super.onListenerDisconnected()
        requestRebindSafe(this)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        val pkg = statusBarNotification.packageName ?: return

        // Never process our own re-emitted notifications.
        if (pkg == packageName) return

        val notification = statusBarNotification.notification ?: return

        // Skip pure group summary containers for non-Maps apps unless it looks like an active call.
        val isCallLikeSummary = notification.category == Notification.CATEGORY_CALL ||
            notification.fullScreenIntent != null
        if ((notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 &&
            pkg !in SupportedApps.GOOGLE_MAPS_PACKAGES &&
            !isCallLikeSummary
        ) return

        when {
            pkg in SupportedApps.GOOGLE_MAPS_PACKAGES -> handleGoogleMaps(statusBarNotification, forceEmit = false)
            isSupportedOttPackage(pkg) -> handleOttNotification(statusBarNotification)
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val statusBarNotification = sbn ?: return
        val pkg = statusBarNotification.packageName ?: return

        when {
            pkg in SupportedApps.GOOGLE_MAPS_PACKAGES -> {
                val notification = statusBarNotification.notification
                val isOngoingOrNav = notification != null && (
                    (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0 ||
                        notification.category == Notification.CATEGORY_NAVIGATION
                    )
                val isGroupSummary = notification != null &&
                    (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
                if (isOngoingOrNav && !isGroupSummary) {
                    navThrottle.reset()
                    cachedMapsExitIntent = null
                }
            }
            isSupportedOttPackage(pkg) -> {
                if (activeCalls.remove(statusBarNotification.key) != null && activeCalls.isEmpty()) {
                    stopCallLoop()
                }
            }
        }
    }

    override fun onDestroy() {
        isConnected = false
        if (instanceRef?.get() === this) {
            instanceRef = null
        }
        stopCallLoop()
        super.onDestroy()
    }

    private fun scanActiveMapsNotifications(forceEmit: Boolean, reportIfMissing: Boolean): Boolean {
        val activeList = try {
            activeNotifications
        } catch (e: SecurityException) {
            if (reportIfMissing) {
                prefs.lastMapsDebug = "[${nowTime()}] " +
                    getString(R.string.log_active_notifs_error, e.message.orEmpty())
            }
            return false
        } ?: return false

        val mapsNotifications = activeList.filter { it.packageName in SupportedApps.GOOGLE_MAPS_PACKAGES }
        if (mapsNotifications.isEmpty()) {
            if (reportIfMissing) {
                prefs.lastMapsDebug = "[${nowTime()}] " + getString(R.string.log_no_maps_running)
            }
            return false
        }

        // Process non-summary navigation notifications first.
        val sorted = mapsNotifications.sortedBy { sbn ->
            val n = sbn.notification
            val isSummary = (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0
            val isNav = n.category == Notification.CATEGORY_NAVIGATION
            when {
                !isSummary && isNav -> 0
                !isSummary -> 1
                else -> 2
            }
        }

        var foundAny = false
        for (sbn in sorted) {
            if (handleGoogleMaps(sbn, forceEmit = forceEmit)) {
                foundAny = true
            }
        }
        return foundAny
    }

    private fun handleGoogleMaps(sbn: StatusBarNotification, forceEmit: Boolean): Boolean {
        val notification = sbn.notification ?: return false
        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val category = notification.category.orEmpty()

        if (!prefs.mapsEnabled) {
            prefs.lastMapsDebug = "[${nowTime()}] " + getString(R.string.log_maps_toggle_off)
            return false
        }

        // NOTE: Intentionally DO NOT skip FLAG_ONGOING_EVENT because Maps navigation
        // notifications are pinned/ongoing.
        val extras = notification.extras

        val titleBig = extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()
        val titleRegular = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val title = listOf(titleRegular, titleBig).firstOrNull { it.isNotBlank() }.orEmpty()

        val textRegular = extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val textLinesList = extras?.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val subText = extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val infoText = extras?.getCharSequence(Notification.EXTRA_INFO_TEXT)?.toString()?.trim().orEmpty()
        val summaryText = extras?.getCharSequence(Notification.EXTRA_SUMMARY_TEXT)?.toString()?.trim().orEmpty()
        val ticker = notification.tickerText?.toString()?.trim().orEmpty()

        // Extract text from custom RemoteViews (Google Maps often renders turn-by-turn text there).
        val remoteTexts = extractRemoteViewTexts(sbn.packageName, notification)

        // Do NOT drop EXTRA_BIG_TEXT or EXTRA_TEXT_LINES just because EXTRA_TEXT is non-blank!
        val primaryText = listOf(textRegular, bigText, textLinesList.joinToString(" · "))
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        val primarySub = listOf(subText, infoText, summaryText, ticker)
            .firstOrNull { it.isNotBlank() }
            .orEmpty()

        val extraCandidates = buildList {
            if (titleBig.isNotBlank() && titleBig != title) add(titleBig)
            if (bigText.isNotBlank() && bigText != primaryText) add(bigText)
            addAll(textLinesList)
            if (infoText.isNotBlank()) add(infoText)
            if (summaryText.isNotBlank()) add(summaryText)
            if (ticker.isNotBlank()) add(ticker)
            addAll(remoteTexts)
        }.distinct()

        val hasAnyContent = listOf(title, primaryText, primarySub).any { it.isNotBlank() } ||
            extraCandidates.isNotEmpty()

        val parsedInstruction = MapsNotificationParser.parse(
            title = title,
            text = primaryText,
            subText = primarySub,
            extraCandidates = extraCandidates
        )

        val iconArrow = if (parsedInstruction == null || parsedInstruction.arrow == DirectionArrow.UNKNOWN) {
            detectArrowFromNotificationIcon(notification)
        } else {
            null
        }

        val instruction = when {
            parsedInstruction == null -> null
            parsedInstruction.arrow == DirectionArrow.UNKNOWN && iconArrow != null ->
                parsedInstruction.copy(arrow = iconArrow)
            else -> parsedInstruction
        }

        val rvSummary = if (remoteTexts.isNotEmpty()) {
            " | RV=${remoteTexts.take(8).joinToString("/")}"
        } else {
            ""
        }
        val icoSummary = if (iconArrow != null) " | ICO=${iconArrow.name}" else ""
        val rawSummary = "T='$title' | X='$primaryText' | B='$bigText' | S='$primarySub'$rvSummary$icoSummary" +
            " (cat=$category, ongoing=$isOngoing, sum=$isSummary)"

        if (instruction == null) {
            // Avoid letting an empty group-summary notification overwrite a useful previous log.
            if (!(isSummary && !hasAnyContent && prefs.lastMapsDebug.isNotBlank())) {
                prefs.lastMapsDebug = "[${nowTime()}] " + getString(R.string.log_maps_ignored, rawSummary)
            }
            return false
        }

        cacheMapsExitAction(notification)

        val formatted = instruction.toShortWatchText(
            useText = prefs.useTextDirections,
            useEnglish = !WatchNotifier.isVietnamese(this)
        )
        val shouldSend = forceEmit || navThrottle.shouldEmit(
            instruction = instruction,
            distanceThresholdMeters = prefs.distanceThresholdMeters,
            cooldownSeconds = prefs.cooldownSeconds
        )

        if (!shouldSend) {
            prefs.lastMapsDebug = "[${nowTime()}] " +
                getString(R.string.log_maps_throttled, formatted, rawSummary)
            return true
        }

        val errorReason = WatchNotifier.postNavWithResult(
            context = this,
            shortLine = formatted
        )

        prefs.lastMapsDebug = if (errorReason == null) {
            "[${nowTime()}] " + getString(R.string.log_maps_sent, formatted, rawSummary)
        } else {
            "[${nowTime()}] " + getString(R.string.log_maps_send_error, errorReason, formatted, rawSummary)
        }
        return true
    }

    private fun detectArrowFromNotificationIcon(notification: Notification): DirectionArrow? {
        return try {
            val bitmap = extractLargeIconBitmap(notification) ?: return null
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            MapsArrowBitmapClassifier.classifyArgbPixels(w, h, pixels)
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractLargeIconBitmap(notification: Notification): Bitmap? {
        val maxSize = 64
        try {
            val icon = notification.getLargeIcon()
            if (icon != null) {
                val drawable = icon.loadDrawable(this)
                if (drawable != null) {
                    return drawableToScaledBitmap(drawable, maxSize)
                }
            }
        } catch (_: Throwable) {
        }
        return try {
            @Suppress("DEPRECATION")
            val legacy = notification.largeIcon ?: return null
            if (legacy.width > maxSize || legacy.height > maxSize) {
                val scale = maxSize.toFloat() / maxOf(legacy.width, legacy.height)
                val tw = (legacy.width * scale).toInt().coerceAtLeast(1)
                val th = (legacy.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(legacy, tw, th, true)
            } else {
                legacy
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun drawableToScaledBitmap(drawable: Drawable, maxSize: Int): Bitmap {
        val origW = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSize
        val origH = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSize
        val scale = if (origW > maxSize || origH > maxSize) {
            maxSize.toFloat() / maxOf(origW, origH)
        } else {
            1f
        }
        val w = (origW * scale).toInt().coerceAtLeast(1)
        val h = (origH * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, w, h)
        drawable.draw(canvas)
        return bitmap
    }

    private fun extractRemoteViewTexts(sourcePkg: String, notification: Notification): List<String> {
        val views = listOfNotNull(
            notification.bigContentView,
            notification.contentView
        )
        if (views.isEmpty()) return emptyList()

        val collected = LinkedHashSet<String>()
        for (rv in views) {
            collectTextsByInflating(sourcePkg, rv, collected)
            collectTextsByReflection(rv, collected)
        }
        return collected.toList().take(16)
    }

    private fun collectTextsByInflating(
        sourcePkg: String,
        remoteViews: RemoteViews,
        out: MutableSet<String>
    ) {
        try {
            val remoteContext = createPackageContext(
                sourcePkg,
                Context.CONTEXT_IGNORE_SECURITY
            )
            val parent = FrameLayout(remoteContext)
            val root = remoteViews.apply(remoteContext, parent)
            walkViewTreeForText(root, out)
        } catch (_: Throwable) {
            // Fall back to reflection below.
        }
    }

    private fun walkViewTreeForText(view: View, out: MutableSet<String>) {
        if (view is TextView) {
            val text = view.text?.toString()?.trim()
            if (!text.isNullOrBlank() && text.length >= 2) {
                out.add(text)
            }
        }
        val contentDesc = view.contentDescription?.toString()?.trim()
        if (!contentDesc.isNullOrBlank() && contentDesc.length >= 2) {
            out.add(contentDesc)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                walkViewTreeForText(view.getChildAt(i), out)
            }
        }
    }

    private fun collectTextsByReflection(remoteViews: RemoteViews, out: MutableSet<String>) {
        try {
            val actionsField = RemoteViews::class.java.getDeclaredField("mActions").apply {
                isAccessible = true
            }
            @Suppress("UNCHECKED_CAST")
            val actions = actionsField.get(remoteViews) as? ArrayList<Any> ?: return
            for (action in actions) {
                val actionClass = action.javaClass
                val methodField = try {
                    actionClass.getDeclaredField("methodName").apply { isAccessible = true }
                } catch (_: NoSuchFieldException) {
                    null
                }
                val methodName = methodField?.get(action) as? String ?: continue
                if (methodName == "setText" || methodName == "setContentDescription") {
                    val valueField = try {
                        actionClass.getDeclaredField("value").apply { isAccessible = true }
                    } catch (_: NoSuchFieldException) {
                        null
                    }
                    val value = valueField?.get(action)?.toString()?.trim()
                    if (!value.isNullOrBlank() && value.length >= 2) {
                        out.add(value)
                    }
                }
            }
        } catch (_: Throwable) {
            // Reflection may be blocked on some Android versions; ignore gracefully.
        }
    }

    private fun isSupportedOttPackage(pkg: String): Boolean {
        return SupportedApps.OTT_CALL_APPS.containsKey(pkg) || pkg in prefs.customOttPackages
    }

    private fun resolveOttAppLabel(pkg: String): String? {
        SupportedApps.OTT_CALL_APPS[pkg]?.let { return it }
        if (pkg !in prefs.customOttPackages) return null
        return try {
            val appInfo = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() } ?: pkg
        } catch (_: Exception) {
            pkg
        }
    }

    private fun handleOttNotification(sbn: StatusBarNotification) {
        if (!prefs.ottEnabled) return

        val appLabel = resolveOttAppLabel(sbn.packageName) ?: return
        val notification = sbn.notification ?: return
        val extras = notification.extras

        val personName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                @Suppress("DEPRECATION")
                (extras?.getParcelable<android.app.Person>(Notification.EXTRA_CALL_PERSON))?.name?.toString()
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }

        val title = listOf(
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString(),
            personName
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        val text = listOf(
            extras?.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
            notification.tickerText?.toString()
        ).firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()

        val incoming = isIncomingCall(notification, title, text)
        val channelId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notification.channelId.orEmpty()
        } else {
            ""
        }
        val hasFsi = notification.fullScreenIntent != null

        if (!incoming) {
            // If an existing tracked call transitioned to ongoing/ended, stop repeating it immediately.
            if (activeCalls.remove(sbn.key) != null && activeCalls.isEmpty()) {
                stopCallLoop()
            }
            // Only log call-ish notifications that were skipped so regular chat messages don't spam the log.
            val combinedLower = "$title $text $channelId".lowercase(Locale.ROOT)
            if (combinedLower.contains("call") || combinedLower.contains("gọi") || hasFsi) {
                prefs.lastOttDebug = "[${nowTime()}] OTT skip $appLabel: T='$title' | X='$text' (cat=${notification.category}, ch=$channelId, fsi=$hasFsi)"
            }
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
            val sent = WatchNotifier.postCall(this, appLabel, callerText)
            prefs.lastOttDebug = "[${nowTime()}] OTT ${if (sent) "OK" else "ERR"} $appLabel: $callerText (cat=${notification.category}, ch=$channelId, fsi=$hasFsi)"
            // Emit immediately on arrival, then repeat every 4 seconds until removed.
            startCallLoop()
        }
    }

    private fun isIncomingCall(notification: Notification, title: String, text: String): Boolean {
        val combinedLower = "$title $text".lowercase(Locale.ROOT)
        val channelLower = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notification.channelId.orEmpty().lowercase(Locale.ROOT)
        } else {
            ""
        }

        // Reject outgoing/ongoing channels immediately.
        if (EXCLUDED_CHANNEL_HINTS.any { channelLower.contains(it) }) {
            return false
        }

        // Filter out missed, ended, outgoing, or ongoing call notifications using title/text only
        // (never action labels, since an active incoming call has a "Decline"/"Từ chối" button).
        if (EXCLUDED_CALL_KEYWORDS.any { combinedLower.contains(it) }) {
            return false
        }

        val actions = notification.actions.orEmpty()
        val hasInlineReply = actions.any { !it.remoteInputs.isNullOrEmpty() }
        val actionTitles = actions.mapNotNull { it.title?.toString()?.lowercase(Locale.ROOT) }
        val hasAnswerAction = !hasInlineReply && actionTitles.any { act ->
            ANSWER_ACTION_KEYWORDS.any { act.contains(it) }
        }
        val hasDeclineAction = actionTitles.any { act ->
            DECLINE_ACTION_KEYWORDS.any { act.contains(it) }
        }
        val hasOutgoingOrOngoingAction = actionTitles.any { act ->
            OUTGOING_OR_ONGOING_ACTION_KEYWORDS.any { act.contains(it) }
        }

        // On Android 12+ (CallStyle), android.callType explicitly marks incoming (1) vs ongoing (2).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val callType = notification.extras?.getInt(EXTRA_CALL_TYPE, 0) ?: 0
            if (callType == CALL_TYPE_ONGOING) {
                return false
            }
            if (callType == CALL_TYPE_INCOMING && !hasOutgoingOrOngoingAction) {
                return true
            }
        }

        // An outgoing or active ongoing call shows Hang-up/End/Speaker/Mute with NO Answer button.
        if (hasOutgoingOrOngoingAction && !hasAnswerAction) {
            return false
        }

        val isCallCategory = notification.category == Notification.CATEGORY_CALL
        val template = notification.extras?.getString(Notification.EXTRA_TEMPLATE).orEmpty()
        val isCallStyle = template.contains("CallStyle", ignoreCase = true)

        if (isCallCategory || isCallStyle) {
            return true
        }

        if (notification.category == Notification.CATEGORY_MESSAGE || hasInlineReply) {
            return false
        }

        if (notification.fullScreenIntent != null) {
            return true
        }

        if ((notification.flags and Notification.FLAG_INSISTENT) != 0) {
            return true
        }

        if (CALL_CHANNEL_HINTS.any { channelLower.contains(it) }) {
            return true
        }

        // Note: In Vietnamese, both "Reply" (chat message) and "Answer" (call) are "Trả lời".
        // Only treat action buttons as a call if BOTH an Answer button AND a Decline button exist.
        if (hasAnswerAction && hasDeclineAction) {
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

    private fun nowTime(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    }

    companion object {
        private const val MAX_CALL_REPEAT_DURATION_MS = 60_000L
        private const val EXTRA_CALL_TYPE = "android.callType"
        private const val CALL_TYPE_INCOMING = 1
        private const val CALL_TYPE_ONGOING = 2

        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var connectionListener: ((Boolean) -> Unit)? = null

        private var instanceRef: WeakReference<WatchBridgeListenerService>? = null

        private val CALL_CHANNEL_HINTS = listOf(
            "incoming_call",
            "orca_call",
            "voip_call",
            "call_notification",
            "ringing_call"
        )

        private val EXCLUDED_CHANNEL_HINTS = listOf(
            "outgoing",
            "ongoing_call",
            "active_call"
        )

        private val ANSWER_ACTION_KEYWORDS = listOf(
            "trả lời",
            "chấp nhận",
            "nghe máy",
            "answer",
            "accept"
        )

        private val DECLINE_ACTION_KEYWORDS = listOf(
            "từ chối",
            "kết thúc",
            "gác máy",
            "decline",
            "reject",
            "hang up",
            "end call"
        )

        private val OUTGOING_OR_ONGOING_ACTION_KEYWORDS = listOf(
            "kết thúc",
            "gác máy",
            "tắt máy",
            "hủy cuộc gọi",
            "huỷ cuộc gọi",
            "loa ngoài",
            "tắt tiếng",
            "tắt mic",
            "hang up",
            "end call",
            "cancel",
            "speaker",
            "mute"
        )

        private val INCOMING_CALL_KEYWORDS = listOf(
            "cuộc gọi đến",
            "cuộc gọi âm thanh",
            "cuộc gọi thoại",
            "cuộc gọi video",
            "đang gọi cho bạn",
            "đang gọi đến",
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
            "call from",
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
            "bạn đang gọi",
            "đang kết nối",
            "đang liên hệ",
            "từ chối",
            "declined",
            "đang diễn ra",
            "ongoing call",
            "active call",
            "in call",
            "dialing",
            "connecting",
            "return to call",
            "tap to return",
            "quay lại cuộc gọi",
            "chạm để quay lại"
        )

        fun isListenerEnabled(context: Context): Boolean {
            if (NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)) {
                return true
            }
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val expected = ComponentName(context, WatchBridgeListenerService::class.java)
            return flat.split(":").any { entry ->
                val cn = ComponentName.unflattenFromString(entry)
                cn != null &&
                    cn.packageName == expected.packageName &&
                    cn.className == expected.className
            }
        }

        fun requestRebindSafe(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            if (!isListenerEnabled(context)) return
            try {
                requestRebind(ComponentName(context, WatchBridgeListenerService::class.java))
            } catch (_: Throwable) {
                // Ignore OEM-specific rebind issues.
            }
        }

        /**
         * Triggers an immediate scan of active Google Maps notifications if the listener is connected.
         * Returns true if at least one active Maps notification was found and processed.
         */
        fun triggerActiveMapsScan(forceEmit: Boolean = true): Boolean {
            val service = instanceRef?.get() ?: return false
            return service.scanActiveMapsNotifications(forceEmit = forceEmit, reportIfMissing = true)
        }

        @Volatile
        private var cachedMapsExitIntent: android.app.PendingIntent? = null

        private val EXIT_MAPS_KEYWORDS = listOf(
            "thoát",
            "dừng",
            "kết thúc",
            "exit",
            "stop",
            "end navigation",
            "dismiss"
        )

        internal fun cacheMapsExitAction(notification: Notification) {
            val actions = notification.actions ?: return
            for (action in actions) {
                val label = action.title?.toString()?.lowercase(Locale.ROOT) ?: continue
                if (action.actionIntent != null && EXIT_MAPS_KEYWORDS.any { label.contains(it) }) {
                    cachedMapsExitIntent = action.actionIntent
                    return
                }
            }
        }

        /**
         * Called when the user taps "Stop navigation" on WatchBridge's forwarded notification.
         * Triggers Google Maps' own exit action if cached, clears WatchBridge's nav alert,
         * and resets the throttle engine. Returns true if Google Maps' exit action was sent.
         */
        fun stopNavigationFromUser(context: Context): Boolean {
            var exitedMaps = false
            val exitIntent = cachedMapsExitIntent
            cachedMapsExitIntent = null
            if (exitIntent != null) {
                try {
                    exitIntent.send()
                    exitedMaps = true
                } catch (_: Throwable) {
                    // Fallback: still clear WatchBridge's notification below.
                }
            }
            instanceRef?.get()?.navThrottle?.reset()
            WatchNotifier.cancelNav(context)
            return exitedMaps
        }
    }
}
