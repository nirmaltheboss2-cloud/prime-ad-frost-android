package com.primeadfrost.app

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.getSharedPreferences("prime_ad_frost_prefs", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = sp.getBoolean(KEY_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_ENABLED, value).apply()

    var frostEnabled: Boolean
        get() = sp.getBoolean(KEY_FROST_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_FROST_ENABLED, value).apply()

    var muteEnabled: Boolean
        get() = sp.getBoolean(KEY_MUTE_ENABLED, true)
        set(value) = sp.edit().putBoolean(KEY_MUTE_ENABLED, value).apply()

    /** Grey frost opacity percentage (75..100). Default 92 hides the ad completely. */
    var frostOpacity: Int
        get() = sp.getInt(KEY_FROST_OPACITY, 92).coerceIn(75, 100)
        set(value) = sp.edit().putInt(KEY_FROST_OPACITY, value.coerceIn(75, 100)).apply()

    /** Window blur-behind radius on Android 12+ (20..120). Default 80. */
    var blurRadius: Int
        get() = sp.getInt(KEY_BLUR_RADIUS, 80).coerceIn(20, 120)
        set(value) = sp.edit().putInt(KEY_BLUR_RADIUS, value.coerceIn(20, 120)).apply()

    /** Optional custom keyword or view-id substring for ad detection. */
    var customKeyword: String
        get() = sp.getString(KEY_CUSTOM_KEYWORD, "") ?: ""
        set(value) = sp.edit().putString(KEY_CUSTOM_KEYWORD, value.trim()).apply()

    var lastDetectedHint: String
        get() = sp.getString(KEY_LAST_HINT, "") ?: ""
        set(value) = sp.edit().putString(KEY_LAST_HINT, value).apply()

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_FROST_ENABLED = "frost_enabled"
        private const val KEY_MUTE_ENABLED = "mute_enabled"
        private const val KEY_FROST_OPACITY = "frost_opacity"
        private const val KEY_BLUR_RADIUS = "blur_radius"
        private const val KEY_CUSTOM_KEYWORD = "custom_keyword"
        private const val KEY_LAST_HINT = "last_hint"
    }
}
