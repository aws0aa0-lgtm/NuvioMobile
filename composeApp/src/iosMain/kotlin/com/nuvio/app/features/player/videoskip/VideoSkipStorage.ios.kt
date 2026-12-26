package com.nuvio.app.features.player.videoskip

import com.nuvio.app.core.storage.ProfileScopedKey
import platform.Foundation.NSUserDefaults

internal actual object VideoSkipStorage {
    private const val SETTINGS_KEY = "nuvio_videoskip_settings"
    private const val TITLES_KEY = "nuvio_videoskip_titles"

    actual fun loadSettingsJson(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(ProfileScopedKey.of(SETTINGS_KEY))

    actual fun saveSettingsJson(json: String) {
        NSUserDefaults.standardUserDefaults.setObject(json, forKey = ProfileScopedKey.of(SETTINGS_KEY))
    }

    actual fun loadTitlesJson(): String? =
        NSUserDefaults.standardUserDefaults.stringForKey(ProfileScopedKey.of(TITLES_KEY))

    actual fun saveTitlesJson(json: String) {
        NSUserDefaults.standardUserDefaults.setObject(json, forKey = ProfileScopedKey.of(TITLES_KEY))
    }

    actual fun clearAll() {
        val defaults = NSUserDefaults.standardUserDefaults
        defaults.removeObjectForKey(ProfileScopedKey.of(SETTINGS_KEY))
        defaults.removeObjectForKey(ProfileScopedKey.of(TITLES_KEY))
    }
}
