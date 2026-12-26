package com.nuvio.app.features.player.translate

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.addons.httpRequestRaw
import io.ktor.http.encodeURLQueryComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * Translates parsed [SubtitleCueBlock] lists in fast batches while preserving exact cue alignment.
 *
 * Uses Google Translate's public `gtx` endpoint by default (zero API key required),
 * with optional LibreTranslate support for self-hosted or API-keyed servers.
 */
object SubtitleTranslationEngine {
    private val log = Logger.withTag("SubtitleTranslate")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private const val MAX_BATCH_CUES = 18
    private const val MAX_BATCH_CHARS = 1800
    private const val DEFAULT_LIBRE_URL = "https://libretranslate.com"
    private const val SENTINEL_PREFIX = "[[NUV_"
    private const val SENTINEL_SUFFIX = "]]"
    private val lineBreakPlaceholder = " ⏎ "

    suspend fun translateSubtitleText(
        rawText: String,
        sourceLang: SubtitleTranslationLanguage,
        targetLang: SubtitleTranslationLanguage,
        provider: SubtitleTranslateProvider = SubtitleTranslateProvider.GOOGLE_FREE,
        libreBaseUrl: String = DEFAULT_LIBRE_URL,
        libreApiKey: String = "",
        baseFilename: String = "subtitle",
        onProgress: (SubtitleTranslateProgress) -> Unit = {},
    ): SubtitleTranslateResult {
        val cues = SubtitleFileCodec.parse(rawText)
        require(cues.isNotEmpty()) { "No subtitle cues found" }

        val batches = buildBatches(cues)
        val translatedCues = ArrayList<SubtitleCueBlock>(cues.size)
        var completed = 0
        onProgress(SubtitleTranslateProgress(0, cues.size))

        for (batch in batches) {
            currentCoroutineContext().ensureActive()
            val translatedTexts = translateBatch(
                texts = batch.map { it.text },
                sourceLang = sourceLang.code,
                targetLang = targetLang.code,
                provider = provider,
                libreBaseUrl = libreBaseUrl,
                libreApiKey = libreApiKey,
            )
            batch.forEachIndexed { idx, cue ->
                translatedCues += cue.copy(text = translatedTexts.getOrElse(idx) { cue.text })
            }
            completed += batch.size
            onProgress(SubtitleTranslateProgress(completed, cues.size))
        }

        val srt = SubtitleFileCodec.toSrt(translatedCues, isRtl = targetLang.isRtl)
        val cleanBase = baseFilename
            .substringBeforeLast('.')
            .replace(Regex("""[^a-zA-Z0-9._-]+"""), "_")
            .trim('_')
            .ifBlank { "subtitle" }
        val outputName = "${cleanBase}.${targetLang.code}.srt"
        val savedUri = saveTranslatedSubtitleFile(outputName, srt)

        return SubtitleTranslateResult(
            targetLanguage = targetLang,
            cueCount = translatedCues.size,
            srtContent = srt,
            fileUri = savedUri,
            displayName = outputName,
        )
    }

    internal fun buildBatches(cues: List<SubtitleCueBlock>): List<List<SubtitleCueBlock>> {
        val batches = mutableListOf<List<SubtitleCueBlock>>()
        var current = mutableListOf<SubtitleCueBlock>()
        var charCount = 0

        for (cue in cues) {
            val cueLen = cue.text.length + 18
            if (current.isNotEmpty() && (current.size >= MAX_BATCH_CUES || charCount + cueLen > MAX_BATCH_CHARS)) {
                batches += current
                current = mutableListOf()
                charCount = 0
            }
            current += cue
            charCount += cueLen
        }
        if (current.isNotEmpty()) batches += current
        return batches
    }

    private suspend fun translateBatch(
        texts: List<String>,
        sourceLang: String,
        targetLang: String,
        provider: SubtitleTranslateProvider,
        libreBaseUrl: String,
        libreApiKey: String,
    ): List<String> {
        if (texts.isEmpty()) return emptyList()
        if (texts.size == 1) {
            return listOf(
                translateSingleSafe(texts[0], sourceLang, targetLang, provider, libreBaseUrl, libreApiKey),
            )
        }

        val joined = texts.mapIndexed { idx, text ->
            text.replace('\n', ' ').trim().ifEmpty { " " } +
                if (idx < texts.lastIndex) "\n$SENTINEL_PREFIX$idx$SENTINEL_SUFFIX\n" else ""
        }.joinToString("")

        val translatedJoined = try {
            translateRawText(joined, sourceLang, targetLang, provider, libreBaseUrl, libreApiKey)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            log.w(error) { "Batch translation failed, falling back to per-cue translation" }
            null
        }

        if (translatedJoined != null) {
            val split = splitBySentinels(translatedJoined, texts.size)
            if (split != null) return split
        }

        // Fallback: translate cue by cue if delimiter got mangled by the translation engine.
        return texts.map { text ->
            currentCoroutineContext().ensureActive()
            translateSingleSafe(text, sourceLang, targetLang, provider, libreBaseUrl, libreApiKey)
        }
    }

    internal fun splitBySentinels(translatedJoined: String, expectedCount: Int): List<String>? {
        if (expectedCount <= 1) return listOf(translatedJoined.trim())
        val results = mutableListOf<String>()
        var cursor = 0
        for (idx in 0 until expectedCount - 1) {
            val pattern = Regex("""\[\[\s*NUV\s*_\s*$idx\s*]]""", RegexOption.IGNORE_CASE)
            val match = pattern.find(translatedJoined, startIndex = cursor) ?: return null
            results += translatedJoined.substring(cursor, match.range.first).trim()
            cursor = match.range.last + 1
        }
        results += translatedJoined.substring(cursor).trim()
        return if (results.size == expectedCount && results.none { it.isBlank() }) results else null
    }

    private suspend fun translateSingleSafe(
        text: String,
        sourceLang: String,
        targetLang: String,
        provider: SubtitleTranslateProvider,
        libreBaseUrl: String,
        libreApiKey: String,
    ): String {
        val normalized = text.replace("\n", lineBreakPlaceholder).trim()
        if (normalized.isBlank()) return text
        return try {
            val out = translateRawText(normalized, sourceLang, targetLang, provider, libreBaseUrl, libreApiKey)
            out.replace("⏎", "\n").lines().joinToString("\n") { it.trim() }.trim().ifBlank { text }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            text
        }
    }

    private suspend fun translateRawText(
        text: String,
        sourceLang: String,
        targetLang: String,
        provider: SubtitleTranslateProvider,
        libreBaseUrl: String,
        libreApiKey: String,
    ): String = when (provider) {
        SubtitleTranslateProvider.GOOGLE_FREE -> translateGoogleFree(text, sourceLang, targetLang)
        SubtitleTranslateProvider.LIBRE_TRANSLATE -> translateLibre(text, sourceLang, targetLang, libreBaseUrl, libreApiKey)
    }

    private suspend fun translateGoogleFree(
        text: String,
        sourceLang: String,
        targetLang: String,
    ): String {
        val encodedText = text.encodeURLQueryComponent()
        val sl = sourceLang.ifBlank { "auto" }.encodeURLQueryComponent()
        val tl = targetLang.encodeURLQueryComponent()
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$sl&tl=$tl&dt=t&q=$encodedText"
        val body = httpGetText(url)
        val root = json.parseToJsonElement(body).jsonArray
        val segments = root[0].jsonArray
        return buildString {
            for (item in segments) {
                val part = item.jsonArray.getOrNull(0)?.jsonPrimitive?.content ?: continue
                append(part)
            }
        }
    }

    private suspend fun translateLibre(
        text: String,
        sourceLang: String,
        targetLang: String,
        baseUrl: String,
        apiKey: String,
    ): String {
        val url = "${baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_LIBRE_URL }}/translate"
        val payload = LibreTranslateRequest(
            q = text,
            source = sourceLang.ifBlank { "auto" },
            target = targetLang,
            format = "text",
            apiKey = apiKey.trim().ifBlank { null },
        )
        val response = httpRequestRaw(
            method = "POST",
            url = url,
            headers = mapOf("Content-Type" to "application/json", "Accept" to "application/json"),
            body = json.encodeToString(payload),
        )
        check(response.status in 200..299) { "LibreTranslate HTTP ${response.status}" }
        return json.decodeFromString<LibreTranslateResponse>(response.body).translatedText
    }

    @Serializable
    private data class LibreTranslateRequest(
        val q: String,
        val source: String,
        val target: String,
        val format: String = "text",
        @SerialName("api_key") val apiKey: String? = null,
    )

    @Serializable
    private data class LibreTranslateResponse(
        val translatedText: String = "",
    )
}
