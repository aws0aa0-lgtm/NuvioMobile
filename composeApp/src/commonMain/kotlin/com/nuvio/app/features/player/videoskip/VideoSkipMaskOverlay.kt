package com.nuvio.app.features.player.videoskip

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.videoskip_overlay_blurred
import nuvio.composeapp.generated.resources.videoskip_overlay_hidden
import org.jetbrains.compose.resources.stringResource

/**
 * Covers the video surface during VideoSkip `BLANK` or `BLUR` segments.
 * Deliberately does not intercept pointer events so taps still reveal player controls.
 */
@Composable
internal fun VideoSkipMaskOverlay(
    action: VideoSkipAction?,
    segment: VideoSkipSegment?,
    modifier: Modifier = Modifier,
) {
    val visible = action == VideoSkipAction.BLANK || action == VideoSkipAction.BLUR
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val alpha = if (action == VideoSkipAction.BLANK) 1f else 0.92f
        val categoryText = segment?.let { videoSkipCategoryLabel(it.category) }.orEmpty()
        val label = if (action == VideoSkipAction.BLANK) {
            stringResource(Res.string.videoskip_overlay_hidden, categoryText)
        } else {
            stringResource(Res.string.videoskip_overlay_blurred, categoryText)
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = alpha)),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.White.copy(alpha = 0.12f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }
        }
    }
}
