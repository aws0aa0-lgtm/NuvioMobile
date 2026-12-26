package com.nuvio.app.features.player.translate

import kotlinx.serialization.Serializable

/**
 * Single timed cue preserving exact timestamps for subtitle file translation.
 */
data class SubtitleCueBlock(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val prefixTag: String = "",
    val suffixTag: String = "",
)

/**
 * Supported translation languages for subtitle files.
 */
enum class SubtitleTranslationLanguage(
    val code: String,
    val nativeLabel: String,
    val isRtl: Boolean = false,
) {
    AUTO("auto", "Auto-detect"),
    ARABIC("ar", "العربية", isRtl = true),
    ENGLISH("en", "English"),
    FRENCH("fr", "Français"),
    SPANISH("es", "Español"),
    GERMAN("de", "Deutsch"),
    TURKISH("tr", "Türkçe"),
    ITALIAN("it", "Italiano"),
    PORTUGUESE("pt", "Português"),
    RUSSIAN("ru", "Русский"),
    PERSIAN("fa", "فارسی", isRtl = true),
    KURDISH_SORANI("ckb", "کوردی (سۆرانی)", isRtl = true),
    JAPANESE("ja", "日本語"),
    KOREAN("ko", "한국어"),
    CHINESE("zh-CN", "中文"),
    HINDI("hi", "हिन्दी");

    companion object {
        val targetLanguages: List<SubtitleTranslationLanguage> =
            entries.filter { it != AUTO }

        val sourceLanguages: List<SubtitleTranslationLanguage> =
            listOf(AUTO, ENGLISH, FRENCH, SPANISH, GERMAN, TURKISH, JAPANESE, KOREAN, CHINESE, RUSSIAN, ITALIAN, PORTUGUESE, ARABIC, PERSIAN)
    }
}

@Serializable
enum class SubtitleTranslateProvider {
    GOOGLE_FREE,
    LIBRE_TRANSLATE,
}

data class SubtitleTranslateProgress(
    val completedCues: Int,
    val totalCues: Int,
) {
    val fraction: Float
        get() = if (totalCues <= 0) 0f else (completedCues.toFloat() / totalCues.toFloat()).coerceIn(0f, 1f)
}

data class SubtitleTranslateResult(
    val targetLanguage: SubtitleTranslationLanguage,
    val cueCount: Int,
    val srtContent: String,
    val fileUri: String?,
    val displayName: String,
)
