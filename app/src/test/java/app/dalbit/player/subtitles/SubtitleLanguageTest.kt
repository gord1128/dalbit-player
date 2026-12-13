package app.dalbit.player.subtitles

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleLanguageTest {
    private fun guess(name: String, text: String): String? {
        val directory = Files.createTempDirectory("sublang").toFile()
        try {
            val file = File(directory, name).apply { writeText(text) }
            return SubtitleLanguage.guess(file.path)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun `korean SMI with an English style block is Korean`() {
        val smi = """
            <SAMI><HEAD><STYLE><!-- P { font-family: Arial } .KRCC { Name: Korean; lang: ko-KR } --></STYLE></HEAD>
            <BODY><SYNC Start=1000><P Class=KRCC>사진부에 어서 와
            <SYNC Start=3000><P Class=KRCC>스마트폰 가지고 있어?
            <SYNC Start=5000><P Class=KRCC>선배도 졸업 축하합니다</BODY></SAMI>
        """.trimIndent()
        assertEquals("ko", guess("smi", smi))
    }

    @Test
    fun `bilingual Korean and English SMI counts as Korean`() {
        val smi = """
            <SAMI><BODY><SYNC Start=1000><P Class=KRCC>사진부에 어서 와<br>Welcome to the Photography Club.
            <SYNC Start=3000><P Class=KRCC>스마트폰 가지고 있어?<br>Do you have a phone?</BODY></SAMI>
        """.trimIndent()
        assertEquals("ko", guess("episode.smi", smi))
    }

    @Test
    fun `English ASS ignores the header and override tags`() {
        val ass = """
            [Script Info]
            Title: 사진부
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:03.00,Default,,0,0,0,,{\i1}Welcome to the Photography Club.{\i0}
            Dialogue: 0,0:00:04.00,0:00:06.00,Default,,0,0,0,,Do you have a phone? It's for the club.
            Dialogue: 0,0:00:07.00,0:00:09.00,Default,,0,0,0,,Congratulations to you too, on your graduation.
        """.trimIndent()
        assertEquals("en", guess("subs.ass", ass))
    }

    @Test
    fun `Japanese SRT is Japanese despite kanji`() {
        val srt = "1\n00:00:01,000 --> 00:00:03,000\n写真部へようこそ\n\n2\n00:00:04,000 --> 00:00:06,000\nスマホ持ってる？卒業おめでとうございます\n"
        assertEquals("ja", guess("subs.srt", srt))
    }

    @Test
    fun `French stays unknown rather than being called English`() {
        val srt = "1\n00:00:01,000 --> 00:00:03,000\nBienvenue au club de photographie.\n\n2\n00:00:04,000 --> 00:00:06,000\nEst-ce que tu as un téléphone ? Félicitations pour ton diplôme.\n"
        assertNull(guess("subs.srt", srt))
    }

    @Test
    fun `too little text is unknown`() {
        assertNull(guess("subs.srt", "1\n00:00:01,000 --> 00:00:03,000\nOK\n"))
    }
}
