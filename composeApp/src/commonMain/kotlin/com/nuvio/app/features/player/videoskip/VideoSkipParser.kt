package com.nuvio.app.features.player.videoskip

import kotlin.math.floor

/**
 * Parses scene-filter files from multiple open formats into [VideoSkipSegment] items:
 * 1. Official VideoSkip `.skp` (VTT-like cues with category, severity 1..3, action keywords, `//` ignore, `(note)`).
 * 2. MPlayer / Kodi / SensibleCinema `.edl` (`start end action`: 0=skip, 1=mute, 2=scene marker/ignored, 3=skip).
 * 3. MovieContentFilter `.mcf` / WebVTT `.vtt` cues.
 * 4. Simple timestamp lists (`MM:SS - MM:SS ...` or `HH:MM:SS --> HH:MM:SS ...`).
 */
object VideoSkipParser {

    private val skpCueRegex = Regex(
        pattern = """^\s*(\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d+)?)\s*(?:--+>|->|–|—|-)\s*(\d{1,2}:\d{2}(?::\d{2})?(?:[.,]\d+)?)(?:\s+(.*))?$""",
    )
    private val edlLineRegex = Regex(
        pattern = """^\s*(\d+(?:\.\d+)?)\s+(\d+(?:\.\d+)?)\s+([0-3])(?:\s+(.*))?$""",
    )
    private val parenthesizedNoteRegex = Regex("""\(([^)]*)\)""")
    private val bracketPositionRegex = Regex("""\[[^\]]*]""")
    private val severityDigitRegex = Regex("""\b([1-3])\b""")
    private val anyDigitRegex = Regex("""\d""")

    private val sexPattern = Regex("""\b(?:sex|nud|erot|kiss|intima|cleav|breast|butt|genit)""")
    private val violencePattern = Regex("""\b(?:vio|gor|blood|fight|kill|dead|tortur|gun|stab)""")
    private val profanityPattern = Regex("""\b(?:pro|cur|hat|swear|lang|foul|slur|blasphem)""")
    private val alcoholPattern = Regex("""\b(?:alc|dru|smo|booz|beer|wine|cig|weed|vape|substance)""")
    private val frighteningPattern = Regex("""\b(?:fri|sca|int|horr|jump|terror|disturb)""")
    private val otherPattern = Regex("""\b(?:oth|bor|misc|them)""")

    private val audioActionPattern = Regex("""\b(?:aud|sou|spe|wor|mut)""")
    private val videoActionPattern = Regex("""\b(?:vid|ima|img|bla(?!sphem))""")
    private val blurActionPattern = Regex("""\b(?:blu)""")
    private val fastActionPattern = Regex("""\b(?:fas)""")

    fun parse(rawInput: String): List<VideoSkipSegment> {
        val normalized = rawInput
            .removePrefix("\uFEFF")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
        if (normalized.isBlank()) return emptyList()

        val lines = normalized.lines()
        val segments = mutableListOf<VideoSkipSegment>()
        var index = 0
        var counter = 0

        while (index < lines.size) {
            val line = lines[index].trim()
            if (line.isEmpty() ||
                line.equals("WEBVTT", ignoreCase = true) ||
                line.startsWith("NOTE", ignoreCase = true) ||
                line.startsWith("#") ||
                line.matches(Regex("""^\d+$"""))
            ) {
                index++
                continue
            }

            // Try EDL format first: "<startSec> <endSec> <0|1|2|3> [optional note]"
            val edlMatch = edlLineRegex.matchEntire(line)
            if (edlMatch != null) {
                val start = edlMatch.groupValues[1].toDoubleOrNull()
                val end = edlMatch.groupValues[2].toDoubleOrNull()
                val actionCode = edlMatch.groupValues[3].toIntOrNull()
                val note = edlMatch.groupValues[4].trim()
                if (start != null && end != null && end > start && actionCode != 2) {
                    val action = when (actionCode) {
                        1 -> VideoSkipAction.MUTE
                        else -> VideoSkipAction.SKIP
                    }
                    val parsedMeta = if (note.isNotBlank()) {
                        parseLabel(note, fallbackAction = action, fallbackCategory = VideoSkipCategory.OTHER)
                    } else {
                        ParsedLabel(
                            category = VideoSkipCategory.OTHER,
                            severity = 3,
                            action = action,
                            description = "",
                            ignored = false,
                        )
                    }
                    if (!parsedMeta.ignored) {
                        counter++
                        segments += VideoSkipSegment(
                            startTime = start,
                            endTime = end,
                            category = parsedMeta.category,
                            severity = parsedMeta.severity,
                            action = parsedMeta.action,
                            description = parsedMeta.description,
                            id = "edl_$counter",
                        )
                    }
                }
                index++
                continue
            }

            // Try VideoSkip .skp / WebVTT / simple timestamp range
            val cueMatch = skpCueRegex.matchEntire(line)
            if (cueMatch != null) {
                val start = parseTimestampToSeconds(cueMatch.groupValues[1])
                val end = parseTimestampToSeconds(cueMatch.groupValues[2])
                val inlineRest = cueMatch.groupValues[3].trim()

                val labelLines = mutableListOf<String>()
                if (inlineRest.isNotEmpty()) {
                    labelLines += inlineRest
                }
                var lookahead = index + 1
                while (lookahead < lines.size) {
                    val nextLine = lines[lookahead].trim()
                    if (nextLine.isEmpty()) break
                    if (skpCueRegex.matches(nextLine) || edlLineRegex.matches(nextLine)) break
                    // Skip standalone cue numbers right before the next timestamp
                    if (nextLine.matches(Regex("""^\d+$""")) &&
                        lookahead + 1 < lines.size &&
                        skpCueRegex.matches(lines[lookahead + 1].trim())
                    ) {
                        break
                    }
                    labelLines += nextLine
                    lookahead++
                }
                index = lookahead

                if (start != null && end != null && end > start) {
                    val labelText = labelLines.joinToString(" ").trim()
                    val parsed = parseLabel(labelText)
                    if (!parsed.ignored) {
                        counter++
                        segments += VideoSkipSegment(
                            startTime = start,
                            endTime = end,
                            category = parsed.category,
                            severity = parsed.severity,
                            action = parsed.action,
                            description = parsed.description,
                            id = "skp_$counter",
                        )
                    }
                }
                continue
            }

            index++
        }

        return segments.sortedWith(compareBy<VideoSkipSegment> { it.startTime }.thenBy { it.endTime })
    }

    /**
     * Parses a single VideoSkip label line, e.g. `sex video 3 (nudity scene)` or `profane audio 1 (word)`.
     */
    internal fun parseLabel(
        rawLabel: String,
        fallbackAction: VideoSkipAction = VideoSkipAction.SKIP,
        fallbackCategory: VideoSkipCategory = VideoSkipCategory.SEX,
    ): ParsedLabel {
        if (rawLabel.contains("//")) {
            return ParsedLabel(
                category = fallbackCategory,
                severity = 3,
                action = fallbackAction,
                description = "",
                ignored = true,
            )
        }

        val description = parenthesizedNoteRegex.find(rawLabel)
            ?.groupValues?.getOrNull(1)
            ?.trim()
            .orEmpty()

        val stripped = rawLabel
            .replace(parenthesizedNoteRegex, " ")
            .replace(bracketPositionRegex, " ")
            .replace("<[^>]+>".toRegex(), " ")
            .trim()
            .lowercase()

        val category = when {
            stripped.isBlank() -> fallbackCategory
            sexPattern.containsMatchIn(stripped) -> VideoSkipCategory.SEX
            violencePattern.containsMatchIn(stripped) -> VideoSkipCategory.VIOLENCE
            profanityPattern.containsMatchIn(stripped) -> VideoSkipCategory.PROFANITY
            alcoholPattern.containsMatchIn(stripped) -> VideoSkipCategory.ALCOHOL
            frighteningPattern.containsMatchIn(stripped) -> VideoSkipCategory.FRIGHTENING
            otherPattern.containsMatchIn(stripped) -> VideoSkipCategory.OTHER
            else -> fallbackCategory
        }

        val action = when {
            stripped.isBlank() -> fallbackAction
            audioActionPattern.containsMatchIn(stripped) -> VideoSkipAction.MUTE
            videoActionPattern.containsMatchIn(stripped) -> VideoSkipAction.BLANK
            blurActionPattern.containsMatchIn(stripped) -> VideoSkipAction.BLUR
            fastActionPattern.containsMatchIn(stripped) -> VideoSkipAction.FAST
            else -> fallbackAction
        }

        val severity = when {
            stripped.isBlank() -> 3
            severityDigitRegex.containsMatchIn(stripped) ->
                severityDigitRegex.find(stripped)!!.groupValues[1].toInt()
            anyDigitRegex.containsMatchIn(stripped) ->
                anyDigitRegex.find(stripped)!!.value.toInt().coerceIn(1, 3)
            "high" in stripped || "severe" in stripped -> 3
            "medium" in stripped || "moderate" in stripped -> 2
            "low" in stripped || "mild" in stripped -> 1
            // VideoSkip treats ungraded cues as level 1 by default in JS,
            // except plain timestamps (handled above as severity 3 so they work immediately).
            else -> 1
        }

        val finalDescription = description.ifBlank {
            if (stripped.isNotBlank() && category == fallbackCategory && !sexPattern.containsMatchIn(stripped)) {
                rawLabel.trim()
            } else {
                ""
            }
        }

        return ParsedLabel(
            category = category,
            severity = severity.coerceIn(1, 3),
            action = action,
            description = finalDescription,
            ignored = false,
        )
    }

    /**
     * Parses `HH:MM:SS.sss`, `HH:MM:SS,sss`, or `MM:SS(.sss)` into seconds.
     */
    fun parseTimestampToSeconds(raw: String): Double? {
        val cleaned = raw.trim().replace(',', '.')
        val parts = cleaned.split(':')
        return when (parts.size) {
            3 -> {
                val h = parts[0].toLongOrNull() ?: return null
                val m = parts[1].toLongOrNull() ?: return null
                val s = parts[2].toDoubleOrNull() ?: return null
                if (h < 0 || m !in 0..59 || s < 0.0 || s >= 60.0) null else h * 3600.0 + m * 60.0 + s
            }
            2 -> {
                val m = parts[0].toLongOrNull() ?: return null
                val s = parts[1].toDoubleOrNull() ?: return null
                if (m < 0 || s < 0.0 || s >= 60.0) null else m * 60.0 + s
            }
            1 -> parts[0].toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
            else -> null
        }
    }

    /**
     * Formats seconds into VideoSkip's `H:MM:SS.ss` timestamp format.
     */
    fun formatTimestamp(seconds: Double): String {
        val safe = seconds.coerceAtLeast(0.0)
        val totalHundredths = floor(safe * 100.0 + 0.5).toLong()
        val hundredths = (totalHundredths % 100L).toInt()
        val totalSeconds = totalHundredths / 100L
        val secs = (totalSeconds % 60L).toInt()
        val mins = ((totalSeconds / 60L) % 60L).toInt()
        val hours = totalSeconds / 3600L
        val mm = mins.toString().padStart(2, '0')
        val ss = secs.toString().padStart(2, '0')
        val ff = hundredths.toString().padStart(2, '0')
        return if (hundredths == 0) {
            "$hours:$mm:$ss"
        } else {
            "$hours:$mm:$ss.$ff"
        }
    }

    /**
     * Formats seconds concisely for UI chips (`MM:SS` or `H:MM:SS`).
     */
    fun formatShortTimestamp(seconds: Double): String {
        val totalSeconds = seconds.coerceAtLeast(0.0).toLong()
        val secs = (totalSeconds % 60L).toInt()
        val mins = ((totalSeconds / 60L) % 60L).toInt()
        val hours = totalSeconds / 3600L
        val ss = secs.toString().padStart(2, '0')
        return if (hours > 0L) {
            "$hours:${mins.toString().padStart(2, '0')}:$ss"
        } else {
            "${mins.toString().padStart(2, '0')}:$ss"
        }
    }

    /**
     * Exports segments back to standard VideoSkip `.skp` text format.
     */
    fun toSkp(segments: List<VideoSkipSegment>, title: String = ""): String {
        val sorted = segments
            .filter { it.isValid() }
            .sortedWith(compareBy<VideoSkipSegment> { it.startTime }.thenBy { it.endTime })

        return buildString {
            if (title.isNotBlank()) {
                appendLine("0:00:00")
                appendLine(title.trim())
                appendLine()
            }
            sorted.forEachIndexed { idx, segment ->
                append(formatTimestamp(segment.startTime))
                append(" --> ")
                appendLine(formatTimestamp(segment.endTime))

                val parts = mutableListOf(segment.category.skpToken)
                if (segment.action.skpToken.isNotBlank()) {
                    parts += segment.action.skpToken
                }
                parts += segment.clampedSeverity.toString()
                if (segment.description.isNotBlank()) {
                    val cleanNote = segment.description.replace('(', ' ').replace(')', ' ').trim()
                    if (cleanNote.isNotEmpty()) {
                        parts += "($cleanNote)"
                    }
                }
                appendLine(parts.joinToString(" "))
                if (idx != sorted.lastIndex) appendLine()
            }
        }.trimEnd()
    }

    internal data class ParsedLabel(
        val category: VideoSkipCategory,
        val severity: Int,
        val action: VideoSkipAction,
        val description: String,
        val ignored: Boolean,
    )
}
