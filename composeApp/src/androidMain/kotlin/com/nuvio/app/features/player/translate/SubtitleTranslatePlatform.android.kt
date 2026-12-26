package com.nuvio.app.features.player.translate

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.nuvio.app.features.player.PlayerSettingsStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private const val MAX_SUBTITLE_FILE_BYTES = 5 * 1024 * 1024 // 5 MB

internal actual fun saveTranslatedSubtitleFile(filename: String, srtContent: String): String? {
    val context = PlayerSettingsStorage.applicationContext() ?: return null
    return runCatching {
        val dir = File(context.cacheDir, "translated_subtitles").apply { mkdirs() }
        val safeName = filename.replace(Regex("""[^a-zA-Z0-9._-]+"""), "_").ifBlank { "translated.srt" }
        val file = File(dir, safeName)
        file.writeText(srtContent, Charsets.UTF_8)
        Uri.fromFile(file).toString()
    }.getOrNull()
}

@Composable
internal actual fun rememberSubtitleTextFileImporter(
    onResult: (Result<ImportedSubtitleFile>) -> Unit,
): (() -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onResult)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val resolver = context.contentResolver
                    val displayName = resolver.query(
                        uri,
                        arrayOf(OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null,
                    )?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }?.takeIf { it.isNotBlank() } ?: "subtitle.srt"

                    val bytes = requireNotNull(resolver.openInputStream(uri)) {
                        "Unable to open selected subtitle file"
                    }.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= MAX_SUBTITLE_FILE_BYTES) {
                                "Subtitle file exceeds 5 MB limit"
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }

                    ImportedSubtitleFile(
                        displayName = displayName,
                        content = bytes.decodeToString(),
                    )
                }
            }
            latestResult.value(result)
        }
    }

    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
internal actual fun rememberSubtitleFileSaver(
    onResult: (Result<Unit>) -> Unit,
): ((filename: String, content: String) -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val latestResult = rememberUpdatedState(onResult)
    var pendingContent by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-subrip"),
    ) { uri ->
        val content = pendingContent
        pendingContent = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    }
                    Unit
                }
            }
            latestResult.value(result)
        }
    }

    return { filename, content ->
        pendingContent = content
        launcher.launch(filename)
    }
}
