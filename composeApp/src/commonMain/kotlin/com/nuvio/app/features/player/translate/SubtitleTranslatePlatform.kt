package com.nuvio.app.features.player.translate

import androidx.compose.runtime.Composable

internal data class ImportedSubtitleFile(
    val displayName: String,
    val content: String,
)

/**
 * Saves translated `.srt` content to a platform-accessible local cache file and returns its URI (e.g. `file:///...`).
 */
internal expect fun saveTranslatedSubtitleFile(filename: String, srtContent: String): String?

/**
 * Launches a local file picker to import an `.srt`, `.vtt`, or `.ass` subtitle file for translation.
 */
@Composable
internal expect fun rememberSubtitleTextFileImporter(
    onResult: (Result<ImportedSubtitleFile>) -> Unit,
): (() -> Unit)?

/**
 * Lets the user save a translated `.srt` file to a location of their choice (Android SAF `CreateDocument`).
 */
@Composable
internal expect fun rememberSubtitleFileSaver(
    onResult: (Result<Unit>) -> Unit,
): ((filename: String, content: String) -> Unit)?
