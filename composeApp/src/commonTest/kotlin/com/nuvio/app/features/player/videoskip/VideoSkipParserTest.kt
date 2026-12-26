package com.nuvio.app.features.player.videoskip

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VideoSkipParserTest {

    @Test
    fun parsesOfficialVideoSkipSkpFormat() {
        val skp = """
            0:00:00
            Sample Episode

            0:01:10.50 --> 0:01:45.25
            sex video 3 (explicit scene)

            0:02:00 --> 0:02:02.10
            profane audio 1 (bad word)

            0:03:00 --> 0:03:20
            // violence 3 (commented out / ignored)

            0:04:10,000 --> 0:04:30,500
            violence blur 2 (fight scene)

            0:05:00 --> 0:05:15
            alcohol fast 2 (bar scene)

            0:06:00 --> 0:06:03
            blasphemy 2
        """.trimIndent()

        val parsed = VideoSkipParser.parse(skp)
        assertEquals(5, parsed.size)

        assertEquals(70.5, parsed[0].startTime, 0.01)
        assertEquals(105.25, parsed[0].endTime, 0.01)
        assertEquals(VideoSkipCategory.SEX, parsed[0].category)
        assertEquals(VideoSkipAction.BLANK, parsed[0].action)
        assertEquals(3, parsed[0].severity)
        assertEquals("explicit scene", parsed[0].description)

        assertEquals(VideoSkipCategory.PROFANITY, parsed[1].category)
        assertEquals(VideoSkipAction.MUTE, parsed[1].action)
        assertEquals(1, parsed[1].severity)

        assertEquals(VideoSkipCategory.VIOLENCE, parsed[2].category)
        assertEquals(VideoSkipAction.BLUR, parsed[2].action)
        assertEquals(2, parsed[2].severity)

        assertEquals(VideoSkipCategory.ALCOHOL, parsed[3].category)
        assertEquals(VideoSkipAction.FAST, parsed[3].action)
        assertEquals(2, parsed[3].severity)

        assertEquals(VideoSkipCategory.PROFANITY, parsed[4].category)
        assertEquals(VideoSkipAction.SKIP, parsed[4].action)
        assertEquals(2, parsed[4].severity)
    }

    @Test
    fun parsesEdlFormatAndIgnoresSceneMarkers() {
        val edl = """
            12.5 28.0 0 sex 3 (cut scene)
            45.0 47.5 1 profane 2 (mute line)
            60.0 90.0 2 chapter marker
            120.0 135.0 3
        """.trimIndent()

        val parsed = VideoSkipParser.parse(edl)
        assertEquals(3, parsed.size)
        assertEquals(VideoSkipAction.SKIP, parsed[0].action)
        assertEquals(VideoSkipCategory.SEX, parsed[0].category)
        assertEquals(VideoSkipAction.MUTE, parsed[1].action)
        assertEquals(VideoSkipCategory.PROFANITY, parsed[1].category)
        assertEquals(VideoSkipAction.SKIP, parsed[2].action)
        assertEquals(120.0, parsed[2].startTime, 0.01)
    }

    @Test
    fun parsesSimpleTimestampRanges() {
        val text = """
            01:20 - 01:45 sex 3 (skip)
            05:10 - 05:15
        """.trimIndent()

        val parsed = VideoSkipParser.parse(text)
        assertEquals(2, parsed.size)
        assertEquals(80.0, parsed[0].startTime, 0.01)
        assertEquals(105.0, parsed[0].endTime, 0.01)
        assertEquals(VideoSkipCategory.SEX, parsed[0].category)
        assertEquals(3, parsed[0].severity)

        assertEquals(310.0, parsed[1].startTime, 0.01)
        assertEquals(315.0, parsed[1].endTime, 0.01)
        assertEquals(3, parsed[1].severity)
    }

    @Test
    fun enforcesOfficialThresholdFormula() {
        val mild = VideoSkipSegment(10.0, 20.0, VideoSkipCategory.SEX, severity = 1, action = VideoSkipAction.SKIP)
        val moderate = VideoSkipSegment(10.0, 20.0, VideoSkipCategory.SEX, severity = 2, action = VideoSkipAction.SKIP)
        val severe = VideoSkipSegment(10.0, 20.0, VideoSkipCategory.SEX, severity = 3, action = VideoSkipAction.SKIP)

        val off = VideoSkipSettings(enabled = true, filterLevels = mapOf(VideoSkipCategory.SEX to VideoSkipFilterLevel.OFF))
        val low = VideoSkipSettings(enabled = true, filterLevels = mapOf(VideoSkipCategory.SEX to VideoSkipFilterLevel.LOW))
        val med = VideoSkipSettings(enabled = true, filterLevels = mapOf(VideoSkipCategory.SEX to VideoSkipFilterLevel.MEDIUM))
        val high = VideoSkipSettings(enabled = true, filterLevels = mapOf(VideoSkipCategory.SEX to VideoSkipFilterLevel.HIGH))

        assertTrue(!severe.matchesSettings(off))
        assertTrue(severe.matchesSettings(low) && !moderate.matchesSettings(low) && !mild.matchesSettings(low))
        assertTrue(severe.matchesSettings(med) && moderate.matchesSettings(med) && !mild.matchesSettings(med))
        assertTrue(severe.matchesSettings(high) && moderate.matchesSettings(high) && mild.matchesSettings(high))
    }

    @Test
    fun evaluatesOverlappingAndOffsetSegments() {
        val segments = listOf(
            VideoSkipSegment(10.0, 20.0, VideoSkipCategory.SEX, severity = 3, action = VideoSkipAction.SKIP, id = "a"),
            VideoSkipSegment(15.0, 30.0, VideoSkipCategory.SEX, severity = 3, action = VideoSkipAction.SKIP, id = "b"),
            VideoSkipSegment(12.0, 18.0, VideoSkipCategory.PROFANITY, severity = 3, action = VideoSkipAction.MUTE, id = "c"),
            VideoSkipSegment(12.0, 18.0, VideoSkipCategory.VIOLENCE, severity = 3, action = VideoSkipAction.BLUR, id = "d"),
            VideoSkipSegment(14.0, 17.0, VideoSkipCategory.VIOLENCE, severity = 3, action = VideoSkipAction.BLANK, id = "e"),
        )
        val settings = VideoSkipSettings(
            enabled = true,
            filterLevels = mapOf(
                VideoSkipCategory.SEX to VideoSkipFilterLevel.LOW,
                VideoSkipCategory.PROFANITY to VideoSkipFilterLevel.LOW,
                VideoSkipCategory.VIOLENCE to VideoSkipFilterLevel.LOW,
            ),
        )

        val inside = evaluateVideoSkipAt(segments, settings, positionSec = 18.0, syncOffsetSec = 2.0)
        // With +2s offset, segments cover [12..22], [17..32], [14..20], [14..20], [16..19]
        assertEquals(32.0, inside.skipTargetSec)
        assertNotNull(inside.muteSegment)
        assertEquals(VideoSkipAction.BLANK, inside.maskAction)

        val outside = evaluateVideoSkipAt(segments, settings, positionSec = 5.0, syncOffsetSec = 2.0)
        assertNull(outside.skipTargetSec)
        assertNull(outside.muteSegment)
        assertNull(outside.maskAction)
    }

    @Test
    fun roundTripsToSkpFormat() {
        val original = listOf(
            VideoSkipSegment(65.5, 90.0, VideoSkipCategory.SEX, 3, VideoSkipAction.SKIP, "scene one"),
            VideoSkipSegment(120.0, 122.5, VideoSkipCategory.PROFANITY, 2, VideoSkipAction.MUTE, "bad word"),
        )
        val exported = VideoSkipParser.toSkp(original, title = "Episode 1")
        val reparsed = VideoSkipParser.parse(exported)

        assertEquals(original.size, reparsed.size)
        assertEquals(original[0].startTime, reparsed[0].startTime, 0.01)
        assertEquals(original[0].endTime, reparsed[0].endTime, 0.01)
        assertEquals(original[0].category, reparsed[0].category)
        assertEquals(original[0].action, reparsed[0].action)
        assertEquals(original[0].severity, reparsed[0].severity)
        assertEquals(original[1].action, reparsed[1].action)
    }
}
