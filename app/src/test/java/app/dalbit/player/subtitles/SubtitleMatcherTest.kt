package app.dalbit.player.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleMatcherTest {

    @Test
    fun testMatchKoreanFirstThenExactThenOthers() {
        val siblings = listOf(
            "ep01.en.vtt",
            "ep01.smi",
            "ep010.srt",
            "ep01.KOR.ass",
            "notes.txt",
            "ep01.mkv",
            "ep01.ko-KR.srt"
        )

        val matched = SubtitleMatcher.match("ep01.mkv", siblings)

        assertEquals(
            listOf("ep01.KOR.ass", "ep01.ko-KR.srt", "ep01.smi", "ep01.en.vtt"),
            matched
        )
    }

    @Test
    fun testMatchIsCaseInsensitiveOnExtension() {
        val siblings = listOf("EP01.SRT", "ep01.mkv")

        val matched = SubtitleMatcher.match("ep01.mp4", siblings)

        assertEquals(listOf("EP01.SRT"), matched)
    }

    @Test
    fun testMatchReturnsEmptyWhenNothingFits() {
        val siblings = listOf("ep01.mkv", "notes.txt", "ep02.srt", "ep010.srt")

        val matched = SubtitleMatcher.match("ep01.mkv", siblings)

        assertTrue(matched.isEmpty())
    }

    @Test
    fun testSubtitleExtensionsContainsAllSupportedFormats() {
        assertEquals(
            setOf("smi", "sami", "srt", "ass", "ssa", "vtt"),
            SubtitleMatcher.SUBTITLE_EXTENSIONS
        )
    }
}
