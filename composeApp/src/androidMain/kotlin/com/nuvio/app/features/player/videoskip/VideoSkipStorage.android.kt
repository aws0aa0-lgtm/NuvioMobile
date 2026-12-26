package com.nuvio.app.features.player.videoskip

import android.content.Context
import android.content.SharedPreferences
import com.nuvio.app.core.storage.ProfileScopedKey
import com.nuvio.app.features.player.PlayerSettingsStorage

internal actual object VideoSkipStorage {
    private const val PREFS_NAME = "nuvio_videoskip"
    private const val SETTINGS_KEY = "videoskip_settings"
    private const val TITLES_KEY = "videoskip_titles"

    private fun prefs(): SharedPreferences? =
        PlayerSettingsStorage.applicationContext()?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    actual fun loadSettingsJson(): String? =
        prefs()?.getString(ProfileScopedKey.of(SETTINGS_KEY), null)

    actual fun saveSettingsJson(json: String) {
        prefs()?.edit()?.putString(ProfileScopedKey.of(SETTINGS_KEY), json)?.apply()
    }

    actual fun loadTitlesJson(): String? =
        prefs()?.getString(ProfileScopedKey.of(TITLES_KEY), null)

    actual fun saveTitlesJson(json: String) {
        prefs()?.edit()?.putString(ProfileScopedKey.of(TITLES_KEY), json)?.apply()
    }

    actual fun clearAll() {
        prefs()?.edit()
            ?.remove(ProfileScopedKey.of(SETTINGS_KEY))
            ?.remove(ProfileScopedKey.of(TITLES_KEY))
            ?.apply()
    }
}
