package com.watchbridge.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Centralised SharedPreferences wrapper so adding new options later stays simple.
 */
class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var mapsEnabled: Boolean
        get() = sp.getBoolean(KEY_MAPS_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_MAPS_ENABLED, value).apply()

    var useTextDirections: Boolean
        get() = sp.getBoolean(KEY_USE_TEXT_DIRECTIONS, false)
        set(value) = sp.edit().putBoolean(KEY_USE_TEXT_DIRECTIONS, value).apply()

    var ottEnabled: Boolean
        get() = sp.getBoolean(KEY_OTT_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_OTT_ENABLED, value).apply()

    var distanceThresholdMeters: Int
        get() = sp.getInt(KEY_DISTANCE_THRESHOLD, DEFAULT_DISTANCE_THRESHOLD_M)
            .coerceIn(MIN_DISTANCE_THRESHOLD_M, MAX_DISTANCE_THRESHOLD_M)
        set(value) = sp.edit()
            .putInt(KEY_DISTANCE_THRESHOLD, value.coerceIn(MIN_DISTANCE_THRESHOLD_M, MAX_DISTANCE_THRESHOLD_M))
            .apply()

    var cooldownSeconds: Int
        get() = sp.getInt(KEY_COOLDOWN_SECONDS, DEFAULT_COOLDOWN_SECONDS).coerceAtLeast(1)
        set(value) = sp.edit().putInt(KEY_COOLDOWN_SECONDS, value.coerceAtLeast(1)).apply()

    var callRepeatSeconds: Int
        get() = sp.getInt(KEY_CALL_REPEAT_SECONDS, DEFAULT_CALL_REPEAT_SECONDS).coerceAtLeast(2)
        set(value) = sp.edit().putInt(KEY_CALL_REPEAT_SECONDS, value.coerceAtLeast(2)).apply()

    var lastMapsDebug: String
        get() = sp.getString(KEY_LAST_MAPS_DEBUG, "").orEmpty()
        set(value) = sp.edit().putString(KEY_LAST_MAPS_DEBUG, value).apply()

    var lastOttDebug: String
        get() = sp.getString(KEY_LAST_OTT_DEBUG, "").orEmpty()
        set(value) = sp.edit().putString(KEY_LAST_OTT_DEBUG, value).apply()

    var customOttPackages: Set<String>
        get() = sp.getStringSet(KEY_CUSTOM_OTT_PACKAGES, emptySet())
            ?.toSet()
            .orEmpty()
        set(value) = sp.edit()
            .putStringSet(KEY_CUSTOM_OTT_PACKAGES, HashSet(value))
            .apply()

    fun registerOnChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        sp.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterOnChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        sp.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val PREFS_NAME = "watchbridge_prefs"
        private const val KEY_MAPS_ENABLED = "maps_enabled"
        private const val KEY_USE_TEXT_DIRECTIONS = "use_text_directions"
        private const val KEY_OTT_ENABLED = "ott_enabled"
        private const val KEY_DISTANCE_THRESHOLD = "distance_threshold_m"
        private const val KEY_COOLDOWN_SECONDS = "cooldown_seconds"
        private const val KEY_CALL_REPEAT_SECONDS = "call_repeat_seconds"
        const val KEY_LAST_MAPS_DEBUG = "last_maps_debug"
        const val KEY_LAST_OTT_DEBUG = "last_ott_debug"
        private const val KEY_CUSTOM_OTT_PACKAGES = "custom_ott_packages"

        const val DEFAULT_DISTANCE_THRESHOLD_M = 100
        const val MIN_DISTANCE_THRESHOLD_M = 20
        const val MAX_DISTANCE_THRESHOLD_M = 300
        const val DEFAULT_COOLDOWN_SECONDS = 5
        const val DEFAULT_CALL_REPEAT_SECONDS = 4
    }
}
