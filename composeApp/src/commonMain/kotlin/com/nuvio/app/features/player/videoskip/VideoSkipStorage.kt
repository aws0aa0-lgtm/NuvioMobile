package com.nuvio.app.features.player.videoskip

internal expect object VideoSkipStorage {
    fun loadSettingsJson(): String?
    fun saveSettingsJson(json: String)
    fun loadTitlesJson(): String?
    fun saveTitlesJson(json: String)
    fun clearAll()
}
