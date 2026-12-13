package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackLabelsTest {

    @Test
    fun `two and three letter codes map to korean names`() {
        assertEquals("일본어", TrackLabels.koreanName("ja"))
        assertEquals("일본어", TrackLabels.koreanName("jpn"))
        assertEquals("한국어", TrackLabels.koreanName("ko"))
        assertEquals("한국어", TrackLabels.koreanName("kor"))
        assertEquals("영어", TrackLabels.koreanName("en"))
        assertEquals("영어", TrackLabels.koreanName("eng"))
        assertEquals("영어", TrackLabels.koreanName("ENG"))
    }

    @Test
    fun `unknown and unset languages have no name`() {
        assertNull(TrackLabels.koreanName("und"))
        assertNull(TrackLabels.koreanName(""))
        assertNull(TrackLabels.koreanName(null))
        // A code Locale cannot name falls back to the raw code.
        assertEquals("xyz", TrackLabels.koreanName("xyz"))
    }

    @Test
    fun `external subtitle names infer the language before the extension`() {
        assertEquals("ko", TrackLabels.languageFromFilename("name.ko.srt"))
        assertEquals("ko", TrackLabels.languageFromFilename("name.kor.smi"))
        assertEquals("ja", TrackLabels.languageFromFilename("name.jpn.ass"))
        assertEquals("en", TrackLabels.languageFromFilename("name.en.srt"))
        assertEquals("ko", TrackLabels.languageFromFilename("/storage/Movie.KOR.srt"))
    }

    @Test
    fun `names without a language suffix infer nothing`() {
        assertNull(TrackLabels.languageFromFilename("name.srt"))
        assertNull(TrackLabels.languageFromFilename("Movie.2024.srt"))
        assertNull(TrackLabels.languageFromFilename("name.und.srt"))
        assertNull(TrackLabels.languageFromFilename(null))
    }

    @Test
    fun `codec and channel labels are friendly`() {
        assertEquals("AAC", TrackLabels.codecName("aac"))
        assertEquals("FLAC", TrackLabels.codecName("flac"))
        assertEquals("Opus", TrackLabels.codecName("opus"))
        assertEquals("AC-3", TrackLabels.codecName("ac3"))
        assertEquals("E-AC-3", TrackLabels.codecName("eac3"))
        assertEquals("TrueHD", TrackLabels.codecName("truehd"))
        assertEquals("ASS", TrackLabels.codecName("ass"))
        assertEquals("SRT", TrackLabels.codecName("subrip"))
        assertEquals("SMI", TrackLabels.codecName("smi"))
        assertEquals("PGS", TrackLabels.codecName("hdmv_pgs_subtitle"))
        assertEquals("2.0ch", TrackLabels.channelsLabel(2))
        assertEquals("5.1ch", TrackLabels.channelsLabel(6))
        assertEquals("7.1ch", TrackLabels.channelsLabel(8))
        assertNull(TrackLabels.channelsLabel(0))
    }

    @Test
    fun `audio row detail lists language codec channels and flags`() {
        val track = MediaTrack(
            id = 2, type = "audio", title = "Japanese", language = "jpn",
            selected = true, external = false, codec = "eac3", channels = 6, isDefault = true,
        )
        assertEquals("일본어 · E-AC-3 · 5.1ch · 기본", TrackLabels.trackDetail(track))
    }

    @Test
    fun `the language is not repeated when it is already the row label`() {
        val track = MediaTrack(
            id = 4, type = "sub", title = "", language = "ko",
            selected = false, external = true, externalFilename = "/x/name.ko.srt",
            codec = "srt", forced = true,
        )
        assertEquals("한국어", track.displayTitle())
        assertEquals("SRT · 강제 · 외부 파일", TrackLabels.trackDetail(track))
    }
}
