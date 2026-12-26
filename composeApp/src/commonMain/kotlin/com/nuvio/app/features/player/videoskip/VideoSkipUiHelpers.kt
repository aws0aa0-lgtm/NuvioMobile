package com.nuvio.app.features.player.videoskip

import androidx.compose.runtime.Composable
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun videoSkipCategoryLabel(category: VideoSkipCategory): String = when (category) {
    VideoSkipCategory.SEX -> stringResource(Res.string.videoskip_cat_sex)
    VideoSkipCategory.VIOLENCE -> stringResource(Res.string.videoskip_cat_violence)
    VideoSkipCategory.PROFANITY -> stringResource(Res.string.videoskip_cat_profanity)
    VideoSkipCategory.ALCOHOL -> stringResource(Res.string.videoskip_cat_alcohol)
    VideoSkipCategory.FRIGHTENING -> stringResource(Res.string.videoskip_cat_frightening)
    VideoSkipCategory.OTHER -> stringResource(Res.string.videoskip_cat_other)
}

internal suspend fun videoSkipCategoryLabelSuspend(category: VideoSkipCategory): String = when (category) {
    VideoSkipCategory.SEX -> getString(Res.string.videoskip_cat_sex)
    VideoSkipCategory.VIOLENCE -> getString(Res.string.videoskip_cat_violence)
    VideoSkipCategory.PROFANITY -> getString(Res.string.videoskip_cat_profanity)
    VideoSkipCategory.ALCOHOL -> getString(Res.string.videoskip_cat_alcohol)
    VideoSkipCategory.FRIGHTENING -> getString(Res.string.videoskip_cat_frightening)
    VideoSkipCategory.OTHER -> getString(Res.string.videoskip_cat_other)
}

@Composable
internal fun videoSkipLevelLabel(level: VideoSkipFilterLevel): String = when (level) {
    VideoSkipFilterLevel.OFF -> stringResource(Res.string.videoskip_level_off)
    VideoSkipFilterLevel.LOW -> stringResource(Res.string.videoskip_level_low)
    VideoSkipFilterLevel.MEDIUM -> stringResource(Res.string.videoskip_level_medium)
    VideoSkipFilterLevel.HIGH -> stringResource(Res.string.videoskip_level_high)
}

@Composable
internal fun videoSkipActionLabel(action: VideoSkipAction): String = when (action) {
    VideoSkipAction.SKIP -> stringResource(Res.string.videoskip_action_skip)
    VideoSkipAction.MUTE -> stringResource(Res.string.videoskip_action_mute)
    VideoSkipAction.BLANK -> stringResource(Res.string.videoskip_action_blank)
    VideoSkipAction.BLUR -> stringResource(Res.string.videoskip_action_blur)
    VideoSkipAction.FAST -> stringResource(Res.string.videoskip_action_fast)
}

@Composable
internal fun videoSkipSeverityLabel(severity: Int): String = when (severity.coerceIn(1, 3)) {
    1 -> stringResource(Res.string.videoskip_severity_1)
    2 -> stringResource(Res.string.videoskip_severity_2)
    else -> stringResource(Res.string.videoskip_severity_3)
}
