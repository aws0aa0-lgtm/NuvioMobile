package com.nuvio.app.features.player.translate

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SubtitleFileCodecTest {

    @Test
    fun parsesSrtAndPreservesWrapperTags() {
        val srt = """
            1
            00:00:01,500 --> 00:00:04,250
            <i>Hello world!</i>

            2
            00:00:05,000 --> 00:00:07,000
            Line one
            Line two
        """.trimIndent()

        val cues = SubtitleFileCodec.parse(srt)
        assertEquals(2, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(4_250L, cues[0].endMs)
        assertEquals("<i>", cues[0].prefixTag)
        assertEquals("Hello world!", cues[0].text)
        assertEquals("</i>", cues[0].suffixTag)
        assertEquals("Line one\nLine two", cues[1].text)
    }

    @Test
    fun parsesWebVttSkippingMetadataBlocks() {
        val vtt = """
            WEBVTT

            NOTE comment block

            00:01.000 --> 00:03.500 align:center
            Welcome back.
        """.trimIndent()

        val cues = SubtitleFileCodec.parse(vtt)
        assertEquals(1, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_500L, cues[0].endMs)
        assertEquals("Welcome back.", cues[0].text)
    }

    @Test
    fun parsesAssDialogueLinesStrippingOverrideTags() {
        val ass = """
            [Script Info]
            Title: Demo

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.50,0:00:13.75,Default,,0,0,0,,{\an8}First line\NSecond line
        """.trimIndent()

        val cues = SubtitleFileCodec.parse(ass)
        assertEquals(1, cues.size)
        assertEquals(10_500L, cues[0].startMs)
        assertEquals(13_750L, cues[0].endMs)
        assertEquals("First line\nSecond line", cues[0].text)
    }

    @Test
    fun serializesRtlArabicSrtWithRlmPrefix() {
        val cues = listOf(
            SubtitleCueBlock(index = 1, startMs = 2_000L, endMs = 5_000L, text = "مرحباً بالعالم!"),
        )
        val out = SubtitleFileCodec.toSrt(cues, isRtl = true)
        assertTrue(out.contains("00:00:02,000 --> 00:00:05,000"))
        assertTrue(out.contains("\u200Fمرحباً بالعالم!"))
    }

    @Test
    fun splitsBatchedSentinelsWithFlexibleWhitespace() {
        val raw = "مرحباً [[ NUV_0 ]] كيف حالك؟ [[NUV_1]] وداعاً"
        val split = SubtitleTranslationEngine.splitBySentinels(raw, expectedCount = 3)
        assertNotNull(split)
        assertEquals(listOf("مرحباً", "كيف حالك؟", "وداعاً"), split)
    }

    @Test
    fun buildsBoundedTranslationBatches() {
        val cues = (1..40).map { i ->
            SubtitleCueBlock(index = i, startMs = i * 1000L, endMs = (i + 1) * 1000L, text = "Line number $i")
        }
        val batches = SubtitleTranslationEngine.buildBatches(cues)
        assertTrue(batches.size >= 3)
        assertEquals(40, batches.sumOf { it.size })
    }
}
