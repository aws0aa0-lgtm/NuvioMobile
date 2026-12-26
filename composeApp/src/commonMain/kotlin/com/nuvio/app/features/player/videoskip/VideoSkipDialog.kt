package com.nuvio.app.features.player.videoskip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.NuvioToastController
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private enum class VideoSkipTab { LOAD, MARK, FILTERS }

@Composable
internal fun VideoSkipDialog(
    titleKey: String,
    titleLabel: String,
    imdbId: String?,
    season: Int?,
    episode: Int?,
    currentPositionSec: Double,
    settings: VideoSkipSettings,
    titleData: VideoSkipTitleData?,
    onJumpToSec: (Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var activeTab by remember { mutableStateOf(VideoSkipTab.LOAD) }
    val segments = titleData?.segments.orEmpty()
    val activeCount = remember(segments, settings) {
        segments.count { it.matchesSettings(settings) }
    }

    DialogSurface(
        onDismissRequest = onDismiss,
        modifier = Modifier.heightIn(max = 580.dp),
        title = stringResource(Res.string.videoskip_title),
    ) {
        Text(
            text = if (segments.isEmpty()) {
                stringResource(Res.string.videoskip_summary_empty)
            } else {
                stringResource(Res.string.videoskip_summary_active, activeCount, segments.size)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VideoSkipTabButton(
                label = stringResource(Res.string.videoskip_tab_load),
                selected = activeTab == VideoSkipTab.LOAD,
                onClick = { activeTab = VideoSkipTab.LOAD },
                modifier = Modifier.weight(1f),
            )
            VideoSkipTabButton(
                label = stringResource(Res.string.videoskip_tab_mark),
                selected = activeTab == VideoSkipTab.MARK,
                onClick = { activeTab = VideoSkipTab.MARK },
                modifier = Modifier.weight(1f),
            )
            VideoSkipTabButton(
                label = stringResource(Res.string.videoskip_tab_filters),
                selected = activeTab == VideoSkipTab.FILTERS,
                onClick = { activeTab = VideoSkipTab.FILTERS },
                modifier = Modifier.weight(1f),
            )
        }

        Column(modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
            when (activeTab) {
                VideoSkipTab.LOAD -> VideoSkipLoadTab(
                    titleKey = titleKey,
                    titleLabel = titleLabel,
                    imdbId = imdbId,
                    season = season,
                    episode = episode,
                    settings = settings,
                    titleData = titleData,
                )
                VideoSkipTab.MARK -> VideoSkipMarkTab(
                    titleKey = titleKey,
                    titleLabel = titleLabel,
                    currentPositionSec = currentPositionSec,
                    segments = segments,
                    settings = settings,
                    syncOffsetSec = titleData?.syncOffsetSec ?: 0.0,
                    onJumpToSec = { target ->
                        onJumpToSec(target)
                        onDismiss()
                    },
                )
                VideoSkipTab.FILTERS -> VideoSkipFiltersTab(settings = settings)
            }
        }

        DialogButtons {
            DialogButton(
                text = stringResource(Res.string.action_done),
                onClick = onDismiss,
                style = DialogButtonStyle.Primary,
            )
        }
    }
}

@Composable
private fun VideoSkipTabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 8.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Suppress("DEPRECATION")
@Composable
private fun VideoSkipLoadTab(
    titleKey: String,
    titleLabel: String,
    imdbId: String?,
    season: Int?,
    episode: Int?,
    settings: VideoSkipSettings,
    titleData: VideoSkipTitleData?,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var pasteText by remember { mutableStateOf("") }
    var isFetchingRemote by remember { mutableStateOf(false) }

    val importSuccessMsg = stringResource(Res.string.videoskip_import_success, 0)
    val importEmptyMsg = stringResource(Res.string.videoskip_import_empty)
    val copiedMsg = stringResource(Res.string.videoskip_copied_skp)
    val fileImporter = rememberVideoSkipFileImporter { result ->
        result.onSuccess { imported ->
            val parsed = VideoSkipRepository.importForTitle(
                key = titleKey,
                titleLabel = titleLabel,
                sourceLabel = imported.displayName,
                rawText = imported.content,
            )
            if (parsed.isNotEmpty()) {
                if (!settings.enabled) VideoSkipRepository.setEnabled(true)
                NuvioToastController.show(importSuccessMsg.replace("0", parsed.size.toString()), 2_200L)
            } else {
                NuvioToastController.show(importEmptyMsg, 2_200L)
            }
        }.onFailure { err ->
            NuvioToastController.show(err.message ?: importEmptyMsg, 2_500L)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (fileImporter != null) {
            item {
                Surface(
                    onClick = fileImporter,
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FileOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = stringResource(Res.string.videoskip_import_file),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        if (settings.remoteUrlTemplate.isNotBlank()) {
            item {
                Surface(
                    onClick = {
                        if (isFetchingRemote) return@Surface
                        isFetchingRemote = true
                        scope.launch {
                            val resolved = VideoSkipRepository.resolveForTitle(
                                key = titleKey,
                                titleLabel = titleLabel,
                                imdbId = imdbId,
                                season = season,
                                episode = episode,
                                forceRemoteRefresh = true,
                            )
                            isFetchingRemote = false
                            val count = resolved?.segments?.size ?: 0
                            if (count > 0) {
                                NuvioToastController.show(importSuccessMsg.replace("0", count.toString()), 2_200L)
                            } else {
                                NuvioToastController.show(importEmptyMsg, 2_200L)
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(Res.string.videoskip_refresh_remote),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = stringResource(Res.string.videoskip_import_paste),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                BasicTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp, max = 140.dp)
                        .padding(12.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    decorationBox = { innerTextField ->
                        if (pasteText.isEmpty()) {
                            Text(
                                text = stringResource(Res.string.videoskip_paste_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            )
                        }
                        innerTextField()
                    },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    enabled = pasteText.isNotBlank(),
                    onClick = {
                        val parsed = VideoSkipRepository.importForTitle(
                            key = titleKey,
                            titleLabel = titleLabel,
                            sourceLabel = "paste",
                            rawText = pasteText,
                        )
                        if (parsed.isNotEmpty()) {
                            if (!settings.enabled) VideoSkipRepository.setEnabled(true)
                            pasteText = ""
                            NuvioToastController.show(importSuccessMsg.replace("0", parsed.size.toString()), 2_200L)
                        } else {
                            NuvioToastController.show(importEmptyMsg, 2_200L)
                        }
                    },
                ) {
                    Text(stringResource(Res.string.videoskip_import_action))
                }
            }
        }

        // Sync offset control (matches VideoSkip's "Sync times")
        item {
            val offsetSec = titleData?.syncOffsetSec ?: 0.0
            val rounded = ((offsetSec * 10.0).roundToInt()) / 10.0
            val formattedOffset = if (rounded > 0) "+${rounded}s" else "${rounded}s"
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.videoskip_sync_offset, formattedOffset),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { VideoSkipRepository.setSyncOffset(titleKey, titleLabel, rounded - 0.5) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = "-0.5s", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { VideoSkipRepository.setSyncOffset(titleKey, titleLabel, rounded + 0.5) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "+0.5s", modifier = Modifier.size(18.dp))
                    }
                    if (rounded != 0.0) {
                        TextButton(onClick = { VideoSkipRepository.setSyncOffset(titleKey, titleLabel, 0.0) }) {
                            Text(stringResource(Res.string.videoskip_reset))
                        }
                    }
                }
            }
        }

        if (!titleData?.segments.isNullOrEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        onClick = {
                            val exported = VideoSkipParser.toSkp(titleData!!.segments, titleLabel)
                            clipboard.setText(AnnotatedString(exported))
                            NuvioToastController.show(copiedMsg, 1_800L)
                        },
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.videoskip_copy_skp))
                    }
                    TextButton(
                        onClick = { VideoSkipRepository.clearTitle(titleKey) },
                    ) {
                        Icon(
                            Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            stringResource(Res.string.videoskip_clear_title),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoSkipMarkTab(
    titleKey: String,
    titleLabel: String,
    currentPositionSec: Double,
    segments: List<VideoSkipSegment>,
    settings: VideoSkipSettings,
    syncOffsetSec: Double,
    onJumpToSec: (Double) -> Unit,
) {
    var startStr by remember { mutableStateOf(VideoSkipParser.formatTimestamp(currentPositionSec)) }
    var endStr by remember { mutableStateOf(VideoSkipParser.formatTimestamp(currentPositionSec + 10.0)) }
    var selectedCategory by remember { mutableStateOf(VideoSkipCategory.SEX) }
    var selectedSeverity by remember { mutableStateOf(3) }
    var selectedAction by remember { mutableStateOf(VideoSkipAction.SKIP) }
    var note by remember { mutableStateOf("") }

    val savedMsg = stringResource(Res.string.videoskip_mark_saved)
    val invalidMsg = stringResource(Res.string.videoskip_mark_invalid)

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VideoSkipTimeField(
                    label = stringResource(Res.string.videoskip_mark_start),
                    value = startStr,
                    onValueChange = { startStr = it },
                    onSetNow = { startStr = VideoSkipParser.formatTimestamp(currentPositionSec) },
                    modifier = Modifier.weight(1f),
                )
                VideoSkipTimeField(
                    label = stringResource(Res.string.videoskip_mark_end),
                    value = endStr,
                    onValueChange = { endStr = it },
                    onSetNow = { endStr = VideoSkipParser.formatTimestamp(currentPositionSec) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VideoSkipCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(videoSkipCategoryLabel(cat), style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                (1..3).forEach { sev ->
                    FilterChip(
                        selected = selectedSeverity == sev,
                        onClick = { selectedSeverity = sev },
                        label = { Text(videoSkipSeverityLabel(sev), style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                VideoSkipAction.entries.forEach { action ->
                    FilterChip(
                        selected = selectedAction == action,
                        onClick = { selectedAction = action },
                        label = { Text(videoSkipActionLabel(action), style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier.weight(1f),
                ) {
                    BasicTextField(
                        value = note,
                        onValueChange = { note = it },
                        singleLine = true,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            if (note.isEmpty()) {
                                Text(
                                    text = stringResource(Res.string.videoskip_mark_note),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                )
                            }
                            inner()
                        },
                    )
                }
                DialogButton(
                    text = stringResource(Res.string.videoskip_mark_add),
                    onClick = {
                        val s = VideoSkipParser.parseTimestampToSeconds(startStr)
                        val e = VideoSkipParser.parseTimestampToSeconds(endStr)
                        if (s == null || e == null || e <= s) {
                            NuvioToastController.show(invalidMsg, 2_000L)
                            return@DialogButton
                        }
                        VideoSkipRepository.addOrUpdateSegment(
                            key = titleKey,
                            titleLabel = titleLabel,
                            segment = VideoSkipSegment(
                                startTime = s,
                                endTime = e,
                                category = selectedCategory,
                                severity = selectedSeverity,
                                action = selectedAction,
                                description = note.trim(),
                            ),
                        )
                        if (!settings.enabled) VideoSkipRepository.setEnabled(true)
                        note = ""
                        NuvioToastController.show(savedMsg, 1_800L)
                    },
                    style = DialogButtonStyle.Primary,
                )
            }
        }

        if (segments.isNotEmpty()) {
            item {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            }
            items(segments, key = { it.id.ifBlank { "${it.startTime}_${it.endTime}_${it.category}" } }) { segment ->
                val isActive = segment.matchesSettings(settings)
                val startDisplay = VideoSkipParser.formatShortTimestamp(
                    (segment.startTime + syncOffsetSec).coerceAtLeast(0.0),
                )
                val endDisplay = VideoSkipParser.formatShortTimestamp(
                    (segment.endTime + syncOffsetSec).coerceAtLeast(0.0),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isActive) 0.5f else 0.22f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "$startDisplay → $endDisplay · ${videoSkipActionLabel(segment.action)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = buildString {
                                    append(videoSkipCategoryLabel(segment.category))
                                    append(" · ")
                                    append(videoSkipSeverityLabel(segment.clampedSeverity))
                                    if (segment.description.isNotBlank()) {
                                        append(" · ")
                                        append(segment.description)
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = { onJumpToSec((segment.startTime + syncOffsetSec).coerceAtLeast(0.0)) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { VideoSkipRepository.removeSegment(titleKey, segment.id) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(Res.string.videoskip_delete_segment),
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoSkipTimeField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onSetNow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = stringResource(Res.string.videoskip_mark_now),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable(onClick = onSetNow).padding(horizontal = 4.dp),
            )
        }
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun VideoSkipFiltersTab(settings: VideoSkipSettings) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.videoskip_enable),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = VideoSkipRepository::setEnabled,
                )
            }
        }
        items(VideoSkipCategory.entries, key = { it.storedKey }) { category ->
            val currentLevel = settings.levelFor(category)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = videoSkipCategoryLabel(category),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VideoSkipFilterLevel.entries.forEach { level ->
                        FilterChip(
                            selected = currentLevel == level,
                            enabled = settings.enabled,
                            onClick = { VideoSkipRepository.setFilterLevel(category, level) },
                            label = {
                                Text(
                                    text = videoSkipLevelLabel(level),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
