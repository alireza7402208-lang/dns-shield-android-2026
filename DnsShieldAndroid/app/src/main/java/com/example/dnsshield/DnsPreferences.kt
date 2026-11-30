package com.example.dnsshield

import android.content.Context

class DnsPreferences(context: Context) {
    private val prefs = context.getSharedPreferences("dns_shield_settings", Context.MODE_PRIVATE)

    var language: String
        get() = prefs.getString(KEY_LANGUAGE, "fa") ?: "fa"
        set(value) = prefs.edit().putString(KEY_LANGUAGE, value).apply()

    var profileId: String
        get() = prefs.getString(KEY_PROFILE, "cloudflare") ?: "cloudflare"
        set(value) = prefs.edit().putString(KEY_PROFILE, value).apply()

    var customPrimary: String
        get() = prefs.getString(KEY_CUSTOM_PRIMARY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_PRIMARY, value.trim()).apply()

    var customSecondary: String
        get() = prefs.getString(KEY_CUSTOM_SECONDARY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_CUSTOM_SECONDARY, value.trim()).apply()

    var adBlocking: Boolean
        get() = prefs.getBoolean(KEY_AD_BLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_BLOCK, value).apply()

    var trackerBlocking: Boolean
        get() = prefs.getBoolean(KEY_TRACKER_BLOCK, true)
        set(value) = prefs.edit().putBoolean(KEY_TRACKER_BLOCK, value).apply()

    fun selectedProfile(): DnsProfile? = builtInProfiles.firstOrNull { it.id == profileId }

    fun activeProfile(): DnsProfile? {
        return if (profileId == CUSTOM_PROFILE_ID) {
            DnsProfile(
                id = CUSTOM_PROFILE_ID,
                title = "Custom DNS",
                subtitle = "User-defined DNS servers",
                primary = customPrimary,
                secondary = customSecondary
            )
        } else {
            selectedProfile()
        }
    }

    companion object {
        const val CUSTOM_PROFILE_ID = "custom"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_PROFILE = "profile"
        private const val KEY_CUSTOM_PRIMARY = "custom_primary"
        private const val KEY_CUSTOM_SECONDARY = "custom_secondary"
        private const val KEY_AD_BLOCK = "ad_block"
        private const val KEY_TRACKER_BLOCK = "tracker_block"
    }
}
