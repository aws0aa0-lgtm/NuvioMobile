package com.nuvio.app.features.player.videoskip

import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberVideoSkipFileImporter(
    onResult: (Result<VideoSkipImportedFile>) -> Unit,
): (() -> Unit)? = null
