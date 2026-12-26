package com.nuvio.app.features.player.translate

import androidx.compose.runtime.Composable
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile

@OptIn(ExperimentalForeignApi::class)
internal actual fun saveTranslatedSubtitleFile(filename: String, srtContent: String): String? {
    return runCatching {
        val cachesDir = NSFileManager.defaultManager
            .URLsForDirectory(NSCachesDirectory, NSUserDomainMask)
            .firstOrNull() as? NSURL ?: return null
        val folderUrl = cachesDir.URLByAppendingPathComponent("translated_subtitles") ?: return null
        val folderPath = folderUrl.path ?: return null
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = folderPath,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        val safeName = filename.replace(Regex("""[^a-zA-Z0-9._-]+"""), "_").ifBlank { "translated.srt" }
        val filePath = "$folderPath/$safeName"
        val nsText = NSString.create(string = srtContent)
        val written = nsText.writeToFile(
            path = filePath,
            atomically = true,
            encoding = NSUTF8StringEncoding,
            error = null,
        )
        if (written) NSURL.fileURLWithPath(filePath).absoluteString else null
    }.getOrNull()
}

@Composable
internal actual fun rememberSubtitleTextFileImporter(
    onResult: (Result<ImportedSubtitleFile>) -> Unit,
): (() -> Unit)? = null

@Composable
internal actual fun rememberSubtitleFileSaver(
    onResult: (Result<Unit>) -> Unit,
): ((filename: String, content: String) -> Unit)? = null
