package com.watchbridge.app.data

/**
 * Registry of supported source apps. Add new OTT call packages here when updating.
 */
object SupportedApps {
    const val GOOGLE_MAPS = "com.google.android.apps.maps"

    val OTT_CALL_APPS: Map<String, String> = mapOf(
        "com.zing.zalo" to "Zalo",
        "com.facebook.orca" to "Messenger",
        "org.telegram.messenger" to "Telegram"
    )
}
