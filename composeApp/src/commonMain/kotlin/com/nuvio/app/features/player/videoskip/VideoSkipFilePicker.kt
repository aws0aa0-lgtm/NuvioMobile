package com.nuvio.app.features.player.videoskip

import androidx.compose.runtime.Composable

internal data class VideoSkipImportedFile(
    val displayName: String,
    val content: String,
)

/**
 * Opens a platform file picker for `.skp`, `.edl`, `.mcf`, `.vtt`, or `.txt` skip files.
 * Returns null if the platform does not support picking local files directly.
 */
@Composable
internal expect fun rememberVideoSkipFileImporter(
    onResult: (Result<VideoSkipImportedFile>) -> Unit,
): (() -> Unit)?
