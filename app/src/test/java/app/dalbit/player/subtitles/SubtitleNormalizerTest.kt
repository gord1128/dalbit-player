package app.dalbit.player.subtitles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SubtitleNormalizerTest {

    private fun sampleCp949BrokenSamiBytes(): ByteArray {
        val cp949 = Charset.forName("EUC-KR")
        val content = """
            <SAMI>
            <HEAD>
            <TITLE>Detective Conan Movie 4</TITLE>
            <STYLE TYPE="text/css">
            <!--
            P { font-family: sans-serif; font-size: 14pt; }
            .KRCC { Name: 한국어; lang: ko-KR; }
            -->
            </STYLE>
            </HEAD>
            <BODY>
            <SYNC Start=1000><P Class=KRCC>
            <font color="red">명탐정 코난: <font color=#00ff00>눈동자 속의 암살자
            <SYNC Start=5000><P Class=KRCC>&nbsp;
            <SYNC Start=6000><P Class=KRCC>
            <FONT COLOR="#FFFFFF">란 &amp; 코난 &lt;기억상실&gt;
            </BODY>
            </SAMI>
        """.trimIndent()
        return content.toByteArray(cp949)
    }

    @Test
    fun testNormalizeCp949SamiKeepsFontTagsForColors() {
        val rawBytes = sampleCp949BrokenSamiBytes()
        val normalized = SubtitleNormalizer.normalize(rawBytes, "Detective.Conan.smi")

        assertEquals("sami", normalized.format)
        assertTrue(normalized.cleanText.contains("<font color=\"red\">명탐정 코난: <font color=#00ff00>눈동자 속의 암살자"))
        assertTrue(normalized.cleanText.contains("<SYNC Start=1000>"))
    }

    @Test
    fun testNormalizeUtf8WithBom() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val text = "1\n00:00:01,000 --> 00:00:04,000\n안녕하세요 코난입니다."
        val bytes = bom + text.toByteArray(Charsets.UTF_8)

        val normalized = SubtitleNormalizer.normalize(bytes, "conan.srt")
        assertEquals("srt", normalized.format)
        assertTrue(normalized.cleanText.startsWith("1\n"))
        assertTrue(normalized.cleanText.contains("안녕하세요 코난입니다."))
        assertEquals(Charsets.UTF_8, normalized.targetEncoding)
    }

    @Test
    fun testNormalizeHtmlEntitiesInSami() {
        val rawBytes = sampleCp949BrokenSamiBytes()
        val normalized = SubtitleNormalizer.normalize(rawBytes, "conan.smi")

        assertTrue(normalized.cleanText.contains("란 & 코난 <기억상실>"))
        assertFalse(normalized.cleanText.contains("&amp;"))
        assertFalse(normalized.cleanText.contains("&lt;"))
        assertFalse(normalized.cleanText.contains("&gt;"))
    }

    @Test
    fun testForcedUtf8WinsOverCp949Detection() {
        val bytes = "한국어 자막".toByteArray(SubtitleNormalizer.CP949)

        val normalized = SubtitleNormalizer.normalize(bytes, "conan.srt", Charsets.UTF_8)

        assertFalse(normalized.cleanText.contains("한국어"))
        assertEquals(Charsets.UTF_8, normalized.targetEncoding)
    }

    @Test
    fun testForcedCp949WinsOverUtf8Detection() {
        val bytes = "한국어 자막".toByteArray(Charsets.UTF_8)

        val normalized = SubtitleNormalizer.normalize(bytes, "conan.srt", SubtitleNormalizer.CP949)

        assertEquals(SubtitleNormalizer.CP949, normalized.targetEncoding)
    }

    @Test
    fun testForcedUtf8DropsBom() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        val bytes = bom + "안녕".toByteArray(Charsets.UTF_8)

        val normalized = SubtitleNormalizer.normalize(bytes, "conan.srt", Charsets.UTF_8)

        assertEquals("안녕", normalized.cleanText)
        assertEquals(Charsets.UTF_8, normalized.targetEncoding)
    }

    @Test
    fun testForcedCp949StillCleansSamiEntities() {
        val content = """
            <SAMI>
            <BODY>
            <SYNC Start=1000><P Class=KRCC>
            란 &amp; 코난
            </BODY>
            </SAMI>
        """.trimIndent()
        val bytes = content.toByteArray(SubtitleNormalizer.CP949)

        val normalized = SubtitleNormalizer.normalize(bytes, "conan.smi", SubtitleNormalizer.CP949)

        assertEquals("sami", normalized.format)
        assertTrue(normalized.cleanText.contains("란 & 코난"))
        assertFalse(normalized.cleanText.contains("&amp;"))
    }

    @Test
    fun testNormalizeNonSamiFormatsPreservesTags() {
        val assContent = """
            [Script Info]
            Title: Korean Subtitle
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:04.00,Default,,0,0,0,,{\c&H0000FF&}코난
        """.trimIndent()
        val bytes = assContent.toByteArray(Charsets.UTF_8)

        val normalized = SubtitleNormalizer.normalize(bytes, "conan.ass")
        assertEquals("ass", normalized.format)
        assertTrue(normalized.cleanText.contains("{\\c&H0000FF&}코난"))
    }
}
