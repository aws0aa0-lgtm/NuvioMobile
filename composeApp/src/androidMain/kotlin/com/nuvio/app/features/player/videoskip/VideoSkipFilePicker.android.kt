package com.nuvio.app.features.player.videoskip

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private const val MAX_VIDEO_SKIP_FILE_BYTES = 2 * 1024 * 1024 // 2 MB

@Composable
internal actual fun rememberVideoSkipFileImporter(
    onResult: (Result<VideoSkipImportedFile>) -> Unit,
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
                    }?.takeIf { it.isNotBlank() } ?: "videoskip.skp"

                    val bytes = requireNotNull(resolver.openInputStream(uri)) {
                        "Unable to open selected file"
                    }.use { input ->
                        val output = ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(output.size() + count <= MAX_VIDEO_SKIP_FILE_BYTES) {
                                "Skip file exceeds 2 MB limit"
                            }
                            output.write(buffer, 0, count)
                        }
                        output.toByteArray()
                    }

                    VideoSkipImportedFile(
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
