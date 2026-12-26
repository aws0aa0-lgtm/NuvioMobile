package com.nuvio.app.features.player.videoskip

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.time.Clock

object VideoSkipRepository {
    private val log = Logger.withTag("VideoSkip")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    private var loadedProfileId: Int? = null

    private val _settings = MutableStateFlow(VideoSkipSettings())
    val settings: StateFlow<VideoSkipSettings> = _settings.asStateFlow()

    private val _titles = MutableStateFlow<Map<String, VideoSkipTitleData>>(emptyMap())
    val titles: StateFlow<Map<String, VideoSkipTitleData>> = _titles.asStateFlow()

    private val remoteMissCache = mutableSetOf<String>()

    fun ensureLoaded() {
        val activeProfileId = ProfileRepository.activeProfileId
        if (loadedProfileId == activeProfileId) return
        loadedProfileId = activeProfileId
        remoteMissCache.clear()

        val loadedSettings = VideoSkipStorage.loadSettingsJson()
            ?.takeIf { it.isNotBlank() }
            ?.let { raw ->
                runCatching { json.decodeFromString<VideoSkipSettings>(raw) }
                    .onFailure { log.w(it) { "Failed to decode VideoSkip settings" } }
                    .getOrNull()
            }
            ?: VideoSkipSettings()

        val loadedTitles = VideoSkipStorage.loadTitlesJson()
            ?.takeIf { it.isNotBlank() }
            ?.let { raw ->
                runCatching { json.decodeFromString<Map<String, VideoSkipTitleData>>(raw) }
                    .onFailure { log.w(it) { "Failed to decode VideoSkip titles" } }
                    .getOrNull()
            }
            ?: emptyMap()

        _settings.value = loadedSettings
        _titles.value = loadedTitles
    }

    fun setEnabled(enabled: Boolean) {
        ensureLoaded()
        updateSettings(_settings.value.copy(enabled = enabled))
    }

    fun setFilterLevel(category: VideoSkipCategory, level: VideoSkipFilterLevel) {
        ensureLoaded()
        val updatedLevels = _settings.value.filterLevels.toMutableMap().apply {
            this[category] = level
        }
        updateSettings(_settings.value.copy(filterLevels = updatedLevels))
    }

    fun setNotifyOnAction(notify: Boolean) {
        ensureLoaded()
        updateSettings(_settings.value.copy(notifyOnAction = notify))
    }

    fun setRemoteUrlTemplate(template: String) {
        ensureLoaded()
        remoteMissCache.clear()
        updateSettings(_settings.value.copy(remoteUrlTemplate = template.trim()))
    }

    private fun updateSettings(updated: VideoSkipSettings) {
        _settings.value = updated
        runCatching {
            VideoSkipStorage.saveSettingsJson(json.encodeToString(updated))
        }.onFailure { log.w(it) { "Failed to persist VideoSkip settings" } }
    }

    private fun persistTitles(updated: Map<String, VideoSkipTitleData>) {
        _titles.value = updated
        runCatching {
            VideoSkipStorage.saveTitlesJson(json.encodeToString(updated))
        }.onFailure { log.w(it) { "Failed to persist VideoSkip titles" } }
    }

    /**
     * Builds a stable normalized key for a movie or episode.
     */
    fun buildTitleKey(
        parentMetaId: String?,
        videoId: String?,
        season: Int?,
        episode: Int?,
        isMovie: Boolean,
    ): String {
        val imdbFromVideo = videoId?.substringBefore(':')?.takeIf { it.startsWith("tt") }
        val imdbFromParent = parentMetaId?.substringBefore(':')?.takeIf { it.startsWith("tt") }
        val baseId = (imdbFromVideo ?: imdbFromParent ?: parentMetaId ?: videoId ?: "unknown")
            .trim()
            .lowercase()

        return if (!isMovie && season != null && episode != null) {
            "$baseId:s${season}e${episode}"
        } else {
            baseId
        }
    }

    fun getTitleData(key: String): VideoSkipTitleData? {
        ensureLoaded()
        return _titles.value[key]
    }

    /**
     * Imports raw `.skp`, `.edl`, `.mcf`, `.vtt`, or timestamp text for [key].
     * Returns the parsed segments count, or 0 if no valid cues were found.
     */
    fun importForTitle(
        key: String,
        titleLabel: String,
        sourceLabel: String,
        rawText: String,
    ): List<VideoSkipSegment> {
        ensureLoaded()
        val parsed = VideoSkipParser.parse(rawText)
        if (parsed.isEmpty()) return emptyList()

        val existing = _titles.value[key]
        val updatedEntry = VideoSkipTitleData(
            key = key,
            titleLabel = titleLabel.ifBlank { existing?.titleLabel.orEmpty() },
            sourceLabel = sourceLabel,
            syncOffsetSec = existing?.syncOffsetSec ?: 0.0,
            segments = parsed,
            updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
        )
        persistTitles(_titles.value + (key to updatedEntry))
        remoteMissCache.remove(key)
        return parsed
    }

    fun addOrUpdateSegment(
        key: String,
        titleLabel: String,
        segment: VideoSkipSegment,
    ): VideoSkipTitleData? {
        ensureLoaded()
        if (!segment.isValid()) return null
        val existing = _titles.value[key]
        val newId = segment.id.ifBlank {
            "manual_${Clock.System.now().toEpochMilliseconds()}"
        }
        val normalized = segment.copy(id = newId)
        val merged = (existing?.segments.orEmpty()
            .filterNot { it.id.isNotEmpty() && it.id == newId } + normalized)
            .sortedWith(compareBy<VideoSkipSegment> { it.startTime }.thenBy { it.endTime })

        val updatedEntry = VideoSkipTitleData(
            key = key,
            titleLabel = titleLabel.ifBlank { existing?.titleLabel.orEmpty() },
            sourceLabel = existing?.sourceLabel?.takeIf { it.isNotBlank() } ?: "manual",
            syncOffsetSec = existing?.syncOffsetSec ?: 0.0,
            segments = merged,
            updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
        )
        persistTitles(_titles.value + (key to updatedEntry))
        return updatedEntry
    }

    fun removeSegment(key: String, segmentId: String) {
        ensureLoaded()
        val existing = _titles.value[key] ?: return
        val remaining = existing.segments.filterNot { it.id == segmentId }
        if (remaining.isEmpty()) {
            persistTitles(_titles.value - key)
        } else {
            persistTitles(
                _titles.value + (key to existing.copy(
                    segments = remaining,
                    updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
                )),
            )
        }
    }

    fun setSyncOffset(key: String, titleLabel: String, offsetSec: Double) {
        ensureLoaded()
        val clamped = offsetSec.coerceIn(-120.0, 120.0)
        val existing = _titles.value[key]
        if (existing == null) {
            if (clamped == 0.0) return
            persistTitles(
                _titles.value + (key to VideoSkipTitleData(
                    key = key,
                    titleLabel = titleLabel,
                    syncOffsetSec = clamped,
                    updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
                )),
            )
            return
        }
        persistTitles(
            _titles.value + (key to existing.copy(
                syncOffsetSec = clamped,
                updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
            )),
        )
    }

    fun clearTitle(key: String) {
        ensureLoaded()
        persistTitles(_titles.value - key)
        remoteMissCache.remove(key)
    }

    fun clearAllTitles() {
        ensureLoaded()
        persistTitles(emptyMap())
        remoteMissCache.clear()
    }

    fun clearLocalState() {
        loadedProfileId = null
        remoteMissCache.clear()
        VideoSkipStorage.clearAll()
        _settings.value = VideoSkipSettings()
        _titles.value = emptyMap()
    }

    /**
     * Resolves segments for the active title: returns saved local segments if present,
     * or fetches from the user's configured remote URL template if set.
     *
     * Supported placeholders: `{imdb}`, `{season}`, `{episode}`, `{season2}`, `{episode2}`, `{id}`.
     */
    suspend fun resolveForTitle(
        key: String,
        titleLabel: String,
        imdbId: String?,
        season: Int?,
        episode: Int?,
        forceRemoteRefresh: Boolean = false,
    ): VideoSkipTitleData? {
        ensureLoaded()
        val local = _titles.value[key]
        if (!forceRemoteRefresh && local != null && local.segments.isNotEmpty()) {
            return local
        }

        val currentSettings = _settings.value
        if (!currentSettings.enabled) return local
        val template = currentSettings.remoteUrlTemplate.trim()
        if (template.isBlank()) return local
        if (!forceRemoteRefresh && key in remoteMissCache) return local

        val url = buildRemoteUrl(
            template = template,
            imdbId = imdbId,
            season = season,
            episode = episode,
            fallbackId = key,
        ) ?: return local

        val fetchedText = try {
            httpGetText(url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            log.w(error) { "VideoSkip remote fetch failed for $url" }
            remoteMissCache.add(key)
            return local
        }

        val parsed = VideoSkipParser.parse(fetchedText)
        if (parsed.isEmpty()) {
            remoteMissCache.add(key)
            return local
        }

        val updatedEntry = VideoSkipTitleData(
            key = key,
            titleLabel = titleLabel,
            sourceLabel = "remote",
            syncOffsetSec = local?.syncOffsetSec ?: 0.0,
            segments = parsed,
            updatedAtEpochMs = Clock.System.now().toEpochMilliseconds(),
        )
        persistTitles(_titles.value + (key to updatedEntry))
        return updatedEntry
    }

    internal fun buildRemoteUrl(
        template: String,
        imdbId: String?,
        season: Int?,
        episode: Int?,
        fallbackId: String,
    ): String? {
        val trimmed = template.trim()
        if (trimmed.isBlank()) return null
        if (!trimmed.startsWith("https://", ignoreCase = true) && !trimmed.startsWith("http://", ignoreCase = true)) {
            return null
        }
        val cleanImdb = imdbId?.trim().orEmpty()
        if (trimmed.contains("{imdb}") && cleanImdb.isBlank()) return null
        if ((trimmed.contains("{season}") || trimmed.contains("{season2}")) && season == null) return null
        if ((trimmed.contains("{episode}") || trimmed.contains("{episode2}")) && episode == null) return null

        val s2 = season?.toString()?.padStart(2, '0').orEmpty()
        val e2 = episode?.toString()?.padStart(2, '0').orEmpty()

        return trimmed
            .replace("{imdb}", cleanImdb)
            .replace("{season2}", s2)
            .replace("{episode2}", e2)
            .replace("{season}", season?.toString().orEmpty())
            .replace("{episode}", episode?.toString().orEmpty())
            .replace("{id}", fallbackId)
    }
}
