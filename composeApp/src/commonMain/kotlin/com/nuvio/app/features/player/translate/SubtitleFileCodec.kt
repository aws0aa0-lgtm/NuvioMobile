package com.nuvio.app.features.player.translate

/**
 * Parses `.srt`, `.vtt`, and `.ass`/`.ssa` subtitle files into [SubtitleCueBlock] items
 * while preserving timestamps and basic inline styling tags, and serializes back to valid UTF-8 `.srt`.
 */
object SubtitleFileCodec {

    private val timestampRegex = Regex("""(\d{1,2}):(\d{2}):(\d{2})[.,](\d{1,3})|(\d{1,2}):(\d{2})[.,](\d{1,3})""")
    private val cueRangeRegex = Regex("""([^\s-]+(?:\.\d+|,\d+)?)\s*-->\s*([^\s]+(?:\.\d+|,\d+)?)""")
    private val assTimeRegex = Regex("""(\d+):(\d{2}):(\d{2})\.(\d{2})""")
    private val assOverrideTagRegex = Regex("""\{[^}]*}""")
    private val leadingHtmlTagRegex = Regex("""^((?:<[a-zA-Z][^>]*>\s*)+)""")
    private val trailingHtmlTagRegex = Regex("""((?:\s*</[a-zA-Z][^>]*>)+)$""")
    private val htmlTagStripRegex = Regex("""</?[a-zA-Z][^>]*>""")

    fun parse(rawText: String): List<SubtitleCueBlock> {
        val cleaned = rawText
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (cleaned.isBlank()) return emptyList()

        val head = cleaned.take(4_096).lowercase()
        return when {
            cleaned.trimStart().startsWith("WEBVTT", ignoreCase = true) -> parseVttOrSrt(cleaned, isVtt = true)
            head.contains("[events]") && head.contains("dialogue:") -> parseAss(cleaned)
            else -> parseVttOrSrt(cleaned, isVtt = false)
        }
    }

    private fun parseVttOrSrt(text: String, isVtt: Boolean): List<SubtitleCueBlock> {
        val lines = text.lines()
        val cues = mutableListOf<SubtitleCueBlock>()
        var i = 0
        var counter = 0

        while (i < lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty() ||
                (isVtt && (line.startsWith("WEBVTT", ignoreCase = true) ||
                    line.startsWith("NOTE", ignoreCase = true) ||
                    line.startsWith("STYLE", ignoreCase = true) ||
                    line.startsWith("REGION", ignoreCase = true)))
            ) {
                if (isVtt && (line.startsWith("NOTE") || line.startsWith("STYLE") || line.startsWith("REGION"))) {
                    while (i < lines.size && lines[i].isNotBlank()) i++
                }
                i++
                continue
            }

            val rangeMatch = if (line.contains("-->")) cueRangeRegex.find(line) else null
            if (rangeMatch != null) {
                val startMs = parseTimestampMs(rangeMatch.groupValues[1])
                val endMs = parseTimestampMs(rangeMatch.groupValues[2])
                i++
                val bodyLines = mutableListOf<String>()
                while (i < lines.size) {
                    val bodyLine = lines[i].trimEnd()
                    if (bodyLine.isBlank()) break
                    if (bodyLine.contains("-->")) break
                    bodyLines += bodyLine.trim()
                    i++
                }
                if (startMs != null && endMs != null && endMs > startMs && bodyLines.isNotEmpty()) {
                    val joined = bodyLines.joinToString("\n").trim()
                    if (joined.isNotEmpty()) {
                        counter++
                        val (prefix, core, suffix) = splitWrapperTags(joined)
                        cues += SubtitleCueBlock(
                            index = counter,
                            startMs = startMs,
                            endMs = endMs,
                            text = core,
                            prefixTag = prefix,
                            suffixTag = suffix,
                        )
                    }
                }
                continue
            }
            i++
        }

        return cues
    }

    private fun parseAss(text: String): List<SubtitleCueBlock> {
        val cues = mutableListOf<SubtitleCueBlock>()
        var inEvents = false
        var textColIndex = 9
        var startColIndex = 1
        var endColIndex = 2
        var counter = 0

        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.equals("[Events]", ignoreCase = true)) {
                inEvents = true
                continue
            }
            if (inEvents && line.startsWith("[")) {
                break
            }
            if (!inEvents) continue

            if (line.startsWith("Format:", ignoreCase = true)) {
                val cols = line.substringAfter(':').split(',').map { it.trim().lowercase() }
                cols.indexOf("start").takeIf { it >= 0 }?.let { startColIndex = it }
                cols.indexOf("end").takeIf { it >= 0 }?.let { endColIndex = it }
                cols.indexOf("text").takeIf { it >= 0 }?.let { textColIndex = it }
                continue
            }

            if (!line.startsWith("Dialogue:", ignoreCase = true)) continue
            val payload = line.substringAfter(':').trimStart()
            val parts = payload.split(',', limit = textColIndex + 1)
            if (parts.size <= textColIndex) continue

            val startMs = parseAssTimeMs(parts[startColIndex].trim()) ?: continue
            val endMs = parseAssTimeMs(parts[endColIndex].trim()) ?: continue
            if (endMs <= startMs) continue

            val cleanedText = parts[textColIndex]
                .replace(assOverrideTagRegex, "")
                .replace("\\N", "\n")
                .replace("\\n", "\n")
                .replace("\\h", " ")
                .trim()
            if (cleanedText.isBlank()) continue

            counter++
            cues += SubtitleCueBlock(
                index = counter,
                startMs = startMs,
                endMs = endMs,
                text = cleanedText,
            )
        }
        return cues.sortedBy { it.startMs }
    }

    private fun splitWrapperTags(text: String): Triple<String, String, String> {
        val leading = leadingHtmlTagRegex.find(text)?.groupValues?.getOrNull(1).orEmpty()
        val afterLeading = text.removePrefix(leading)
        val trailing = trailingHtmlTagRegex.find(afterLeading)?.groupValues?.getOrNull(1).orEmpty()
        val inner = afterLeading.removeSuffix(trailing).replace(htmlTagStripRegex, "").trim()
        return if (inner.isEmpty()) Triple("", text.replace(htmlTagStripRegex, "").trim(), "") else Triple(leading, inner, trailing)
    }

    fun parseTimestampMs(raw: String): Long? {
        val match = timestampRegex.find(raw.trim()) ?: return null
        return if (match.groupValues[1].isNotEmpty()) {
            val h = match.groupValues[1].toLongOrNull() ?: return null
            val m = match.groupValues[2].toLongOrNull() ?: return null
            val s = match.groupValues[3].toLongOrNull() ?: return null
            val ms = match.groupValues[4].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            ((h * 3600L + m * 60L + s) * 1000L) + ms
        } else {
            val m = match.groupValues[5].toLongOrNull() ?: return null
            val s = match.groupValues[6].toLongOrNull() ?: return null
            val ms = match.groupValues[7].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            ((m * 60L + s) * 1000L) + ms
        }
    }

    private fun parseAssTimeMs(raw: String): Long? {
        val match = assTimeRegex.matchEntire(raw) ?: return null
        val h = match.groupValues[1].toLongOrNull() ?: return null
        val m = match.groupValues[2].toLongOrNull() ?: return null
        val s = match.groupValues[3].toLongOrNull() ?: return null
        val cs = match.groupValues[4].toLongOrNull() ?: 0L
        return ((h * 3600L + m * 60L + s) * 1000L) + (cs * 10L)
    }

    fun formatSrtTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val millis = safe % 1000L
        val totalSeconds = safe / 1000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        return "${hours.toString().padStart(2, '0')}:" +
            "${minutes.toString().padStart(2, '0')}:" +
            "${seconds.toString().padStart(2, '0')}," +
            millis.toString().padStart(3, '0')
    }

    /**
     * Serializes cues back to valid UTF-8 `.srt` format.
     */
    fun toSrt(cues: List<SubtitleCueBlock>, isRtl: Boolean = false): String = buildString {
        cues.forEachIndexed { idx, cue ->
            appendLine(idx + 1)
            append(formatSrtTimestamp(cue.startMs))
            append(" --> ")
            appendLine(formatSrtTimestamp(cue.endMs))
            val body = cue.text.lines().joinToString("\n") { line ->
                // Add Right-to-Left Mark on RTL lines so punctuation renders cleanly in ExoPlayer & MPV.
                if (isRtl && line.isNotBlank() && !line.startsWith("\u200F")) "\u200F$line" else line
            }
            append(cue.prefixTag)
            append(body)
            appendLine(cue.suffixTag)
            if (idx != cues.lastIndex) appendLine()
        }
    }.trimEnd() + "\n"
}
