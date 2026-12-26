package com.nuvio.app.features.player.videoskip

import kotlinx.serialization.Serializable

/**
 * Content categories matching VideoSkip (.skp) and IMDb Parents Guide.
 */
@Serializable
enum class VideoSkipCategory(
    val storedKey: String,
    val skpToken: String,
) {
    SEX("sex", "sex"),
    VIOLENCE("violence", "violence"),
    PROFANITY("profanity", "profane"),
    ALCOHOL("alcohol", "alcohol"),
    FRIGHTENING("frightening", "frightening"),
    OTHER("other", "other");

    companion object {
        fun fromStoredKey(key: String?): VideoSkipCategory? =
            entries.firstOrNull { it.storedKey.equals(key?.trim(), ignoreCase = true) }
    }
}

/**
 * Enforcement action applied while playback is inside a matching [VideoSkipSegment].
 */
@Serializable
enum class VideoSkipAction(
    val storedKey: String,
    val skpToken: String,
) {
    SKIP("skip", ""),
    MUTE("mute", "audio"),
    BLANK("blank", "video"),
    BLUR("blur", "blur"),
    FAST("fast", "fast");

    companion object {
        fun fromStoredKey(key: String?): VideoSkipAction? =
            entries.firstOrNull { it.storedKey.equals(key?.trim(), ignoreCase = true) }
    }
}

/**
 * Per-category strictness matching VideoSkip's 0..3 slider scale:
 * - OFF (0): show everything
 * - LOW (1): skip/filter only severity 3 (severe)
 * - MEDIUM (2): skip/filter severity 2..3 (moderate & severe)
 * - HIGH (3): skip/filter severity 1..3 (mild, moderate & severe)
 *
 * Official VideoSkip rule: a segment triggers when `(filterLevel.value + segment.severity) > 3`.
 */
@Serializable
enum class VideoSkipFilterLevel(val value: Int) {
    OFF(0),
    LOW(1),
    MEDIUM(2),
    HIGH(3);

    companion object {
        fun fromValue(value: Int): VideoSkipFilterLevel =
            entries.firstOrNull { it.value == value } ?: OFF
    }
}

/**
 * A single flagged scene interval (in seconds, before any per-title sync offset).
 */
@Serializable
data class VideoSkipSegment(
    val startTime: Double,
    val endTime: Double,
    val category: VideoSkipCategory = VideoSkipCategory.SEX,
    val severity: Int = 3,
    val action: VideoSkipAction = VideoSkipAction.SKIP,
    val description: String = "",
    val id: String = "",
) {
    val clampedSeverity: Int get() = severity.coerceIn(1, 3)

    fun isValid(): Boolean =
        startTime.isFinite() && endTime.isFinite() && startTime >= 0.0 && endTime > startTime
}

/**
 * User preferences for VideoSkip scene filtering.
 */
@Serializable
data class VideoSkipSettings(
    val enabled: Boolean = false,
    val filterLevels: Map<VideoSkipCategory, VideoSkipFilterLevel> = defaultVideoSkipFilterLevels(),
    val notifyOnAction: Boolean = true,
    val remoteUrlTemplate: String = "",
) {
    fun levelFor(category: VideoSkipCategory): VideoSkipFilterLevel =
        filterLevels[category] ?: VideoSkipFilterLevel.OFF
}

fun defaultVideoSkipFilterLevels(): Map<VideoSkipCategory, VideoSkipFilterLevel> = mapOf(
    VideoSkipCategory.SEX to VideoSkipFilterLevel.HIGH,
    VideoSkipCategory.VIOLENCE to VideoSkipFilterLevel.OFF,
    VideoSkipCategory.PROFANITY to VideoSkipFilterLevel.MEDIUM,
    VideoSkipCategory.ALCOHOL to VideoSkipFilterLevel.OFF,
    VideoSkipCategory.FRIGHTENING to VideoSkipFilterLevel.OFF,
    VideoSkipCategory.OTHER to VideoSkipFilterLevel.OFF,
)

/**
 * Stored VideoSkip data for a single movie or episode.
 */
@Serializable
data class VideoSkipTitleData(
    val key: String,
    val titleLabel: String = "",
    val sourceLabel: String = "",
    val syncOffsetSec: Double = 0.0,
    val segments: List<VideoSkipSegment> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
)

/**
 * Result of evaluating active VideoSkip segments at the current playback position.
 */
data class VideoSkipEvaluation(
    val skipTargetSec: Double? = null,
    val skipSegment: VideoSkipSegment? = null,
    val muteSegment: VideoSkipSegment? = null,
    val maskAction: VideoSkipAction? = null,
    val maskSegment: VideoSkipSegment? = null,
    val fastSegment: VideoSkipSegment? = null,
) {
    val hasVisualMask: Boolean get() = maskAction == VideoSkipAction.BLANK || maskAction == VideoSkipAction.BLUR
}

/**
 * Official VideoSkip rule: triggers when `(level + severity) > 3`.
 */
fun VideoSkipSegment.matchesSettings(settings: VideoSkipSettings): Boolean {
    if (!settings.enabled || !isValid()) return false
    val level = settings.levelFor(category)
    return (level.value + clampedSeverity) > 3
}

/**
 * Evaluates all matching segments overlapping [positionSec] (applying [syncOffsetSec]).
 * Handles nested/overlapping cues safely:
 * - Multiple SKIP cues resolve to the furthest `endTime` so playback clears the whole block.
 * - Visual masks prefer `BLANK` over `BLUR`.
 */
fun evaluateVideoSkipAt(
    segments: List<VideoSkipSegment>,
    settings: VideoSkipSettings,
    positionSec: Double,
    syncOffsetSec: Double = 0.0,
): VideoSkipEvaluation {
    if (!settings.enabled || segments.isEmpty() || !positionSec.isFinite()) {
        return VideoSkipEvaluation()
    }

    var skipTarget: Double? = null
    var skipSegment: VideoSkipSegment? = null
    var muteSegment: VideoSkipSegment? = null
    var maskAction: VideoSkipAction? = null
    var maskSegment: VideoSkipSegment? = null
    var fastSegment: VideoSkipSegment? = null

    for (segment in segments) {
        if (!segment.matchesSettings(settings)) continue
        val start = (segment.startTime + syncOffsetSec).coerceAtLeast(0.0)
        val end = segment.endTime + syncOffsetSec
        if (end <= start) continue
        if (positionSec < start || positionSec >= end) continue

        when (segment.action) {
            VideoSkipAction.SKIP -> {
                if (skipTarget == null || end > skipTarget) {
                    skipTarget = end
                    skipSegment = segment
                }
            }
            VideoSkipAction.MUTE -> {
                if (muteSegment == null || end > (muteSegment.endTime + syncOffsetSec)) {
                    muteSegment = segment
                }
            }
            VideoSkipAction.BLANK -> {
                if (maskAction != VideoSkipAction.BLANK ||
                    (maskSegment != null && end > maskSegment.endTime + syncOffsetSec)
                ) {
                    maskAction = VideoSkipAction.BLANK
                    maskSegment = segment
                }
            }
            VideoSkipAction.BLUR -> {
                if (maskAction == null) {
                    maskAction = VideoSkipAction.BLUR
                    maskSegment = segment
                } else if (maskAction == VideoSkipAction.BLUR &&
                    maskSegment != null &&
                    end > maskSegment.endTime + syncOffsetSec
                ) {
                    maskSegment = segment
                }
            }
            VideoSkipAction.FAST -> {
                if (fastSegment == null || end > fastSegment.endTime + syncOffsetSec) {
                    fastSegment = segment
                }
            }
        }
    }

    return VideoSkipEvaluation(
        skipTargetSec = skipTarget,
        skipSegment = skipSegment,
        muteSegment = muteSegment,
        maskAction = maskAction,
        maskSegment = maskSegment,
        fastSegment = fastSegment,
    )
}
