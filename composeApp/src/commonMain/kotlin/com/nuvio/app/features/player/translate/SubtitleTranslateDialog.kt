package com.nuvio.app.features.player.translate

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.core.ui.NuvioToastController
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.player.AddonSubtitle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Suppress("DEPRECATION")
@Composable
internal fun SubtitleTranslateDialog(
    selectedAddonSubtitle: AddonSubtitle?,
    onApplyTranslatedSubtitle: (SubtitleTranslateResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    var sourceLang by remember { mutableStateOf(SubtitleTranslationLanguage.AUTO) }
    var targetLang by remember { mutableStateOf(SubtitleTranslationLanguage.ARABIC) }
    var provider by remember { mutableStateOf(SubtitleTranslateProvider.GOOGLE_FREE) }
    var libreUrl by remember { mutableStateOf("https://libretranslate.com") }
    var libreKey by remember { mutableStateOf("") }

    var isDownloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<SubtitleTranslateProgress?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastResult by remember { mutableStateOf<SubtitleTranslateResult?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    val savedToast = stringResource(Res.string.sub_translate_saved)
    val copiedToast = stringResource(Res.string.sub_translate_copied)
    val isBusy = isDownloading || progress != null

    fun startTranslation(name: String, loadText: suspend () -> String) {
        activeJob?.cancel()
        errorMessage = null
        lastResult = null
        isDownloading = true
        progress = null

        activeJob = scope.launch {
            try {
                val rawText = loadText()
                isDownloading = false
                val result = SubtitleTranslationEngine.translateSubtitleText(
                    rawText = rawText,
                    sourceLang = sourceLang,
                    targetLang = targetLang,
                    provider = provider,
                    libreBaseUrl = libreUrl,
                    libreApiKey = libreKey,
                    baseFilename = name,
                    onProgress = { progress = it },
                )
                lastResult = result
                progress = null
                onApplyTranslatedSubtitle(result)
                NuvioToastController.show(
                    getString(Res.string.sub_translate_done, result.cueCount),
                    2_600L,
                )
            } catch (cancelled: CancellationException) {
                isDownloading = false
                progress = null
                throw cancelled
            } catch (err: Exception) {
                isDownloading = false
                progress = null
                val reason = err.message ?: err::class.simpleName.orEmpty()
                errorMessage = getString(Res.string.sub_translate_error, reason)
            }
        }
    }

    val fileImporter = rememberSubtitleTextFileImporter { result ->
        result.onSuccess { imported ->
            startTranslation(imported.displayName) { imported.content }
        }.onFailure { err ->
            errorMessage = err.message
        }
    }

    val fileSaver = rememberSubtitleFileSaver { result ->
        result.onSuccess {
            NuvioToastController.show(savedToast, 2_000L)
        }.onFailure { err ->
            NuvioToastController.show(err.message ?: "Save failed", 2_200L)
        }
    }

    DialogSurface(
        onDismissRequest = {
            if (!isBusy) onDismiss()
        },
        modifier = Modifier.heightIn(max = 580.dp),
        title = stringResource(Res.string.sub_translate_title),
    ) {
        Text(
            text = stringResource(Res.string.sub_translate_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    text = stringResource(Res.string.sub_translate_target_lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SubtitleTranslationLanguage.targetLanguages.forEach { lang ->
                        FilterChip(
                            selected = targetLang == lang,
                            enabled = !isBusy,
                            onClick = { targetLang = lang },
                            label = { Text(lang.nativeLabel, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(Res.string.sub_translate_source_lang),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SubtitleTranslationLanguage.sourceLanguages.forEach { lang ->
                        FilterChip(
                            selected = sourceLang == lang,
                            enabled = !isBusy,
                            onClick = { sourceLang = lang },
                            label = { Text(lang.nativeLabel, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(Res.string.sub_translate_provider),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = provider == SubtitleTranslateProvider.GOOGLE_FREE,
                        enabled = !isBusy,
                        onClick = { provider = SubtitleTranslateProvider.GOOGLE_FREE },
                        label = {
                            Text(
                                stringResource(Res.string.sub_translate_provider_google),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                    FilterChip(
                        selected = provider == SubtitleTranslateProvider.LIBRE_TRANSLATE,
                        enabled = !isBusy,
                        onClick = { provider = SubtitleTranslateProvider.LIBRE_TRANSLATE },
                        label = {
                            Text(
                                stringResource(Res.string.sub_translate_provider_libre),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }

            if (provider == SubtitleTranslateProvider.LIBRE_TRANSLATE) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        TranslateTextInput(
                            label = stringResource(Res.string.sub_translate_libre_url),
                            value = libreUrl,
                            onValueChange = { libreUrl = it },
                            enabled = !isBusy,
                        )
                        TranslateTextInput(
                            label = stringResource(Res.string.sub_translate_libre_key),
                            value = libreKey,
                            onValueChange = { libreKey = it },
                            enabled = !isBusy,
                        )
                    }
                }
            }

            if (selectedAddonSubtitle != null) {
                item {
                    Surface(
                        onClick = {
                            if (isBusy) return@Surface
                            startTranslation(selectedAddonSubtitle.display.ifBlank { "subtitle" }) {
                                httpGetText(selectedAddonSubtitle.url)
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                Icons.Rounded.Translate,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(Res.string.sub_translate_use_active),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = selectedAddonSubtitle.display,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            } else if (fileImporter == null) {
                item {
                    Text(
                        text = stringResource(Res.string.sub_translate_no_active),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (fileImporter != null) {
                item {
                    Surface(
                        onClick = {
                            if (!isBusy) fileImporter()
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(Res.string.sub_translate_pick_file),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }

            if (isDownloading) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(Res.string.sub_translate_downloading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            } else if (progress != null) {
                val p = progress!!
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(Res.string.sub_translate_translating, p.completedCues, p.totalCues),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(
                            progress = { p.fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    Text(
                        text = errorMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            val completed = lastResult
            if (completed != null) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (fileSaver != null) {
                            TextButton(
                                onClick = { fileSaver(completed.displayName, completed.srtContent) },
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(Res.string.sub_translate_save_file))
                            }
                        }
                        TextButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(completed.srtContent))
                                NuvioToastController.show(copiedToast, 1_800L)
                            },
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(Res.string.sub_translate_copy_srt))
                        }
                    }
                }
            }
        }

        DialogButtons {
            if (isBusy) {
                DialogButton(
                    text = stringResource(Res.string.sub_translate_cancel),
                    onClick = {
                        activeJob?.cancel()
                        activeJob = null
                        isDownloading = false
                        progress = null
                    },
                )
            } else {
                DialogButton(
                    text = stringResource(Res.string.action_done),
                    onClick = onDismiss,
                    style = DialogButtonStyle.Primary,
                )
            }
        }
    }
}

@Composable
private fun TranslateTextInput(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                textStyle = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            )
        }
    }
}
