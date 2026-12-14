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
    fun `release aliases resolve instead of ISO lookup`() {
        assertEquals("ko", TrackLabels.languageFromFilename("ep01.kr.srt"))
        assertEquals("ko", TrackLabels.languageFromFilename("ep01.kor.srt"))
        assertEquals("ko", TrackLabels.languageFromFilename("ep01.korean.srt"))
        assertEquals("ja", TrackLabels.languageFromFilename("ep01.jp.srt"))
        assertEquals("ja", TrackLabels.languageFromFilename("ep01.jpn.srt"))
        assertEquals("en", TrackLabels.languageFromFilename("ep01.eng.srt"))
        assertEquals("zh", TrackLabels.languageFromFilename("ep01.chs.srt"))
        assertEquals("zh", TrackLabels.languageFromFilename("ep01.cht.srt"))
    }

    @Test
    fun `modifier tokens after the language are skipped`() {
        assertEquals("ko", TrackLabels.languageFromFilename("ep01.kr.forced.ass"))
        assertEquals("ko", TrackLabels.languageFromFilename("ep01.kor.sdh.srt"))
        assertEquals("ja", TrackLabels.languageFromFilename("ep01.jp.full.ass"))
        assertEquals("ko", TrackLabels.languageFromFilename("ep01.kr.signs.songs.ass"))
        assertEquals("ko", TrackLabels.languageFromFilename("ep01_kr.forced.ass"))
    }

    @Test
    fun `underscore and dash tags only match aliases`() {
        assertEquals("ko", TrackLabels.languageFromFilename("ep01_kr.srt"))
        assertEquals("ja", TrackLabels.languageFromFilename("ep01-jp.srt"))
        assertNull(TrackLabels.languageFromFilename("This_is.srt"))
    }

    @Test
    fun `normalizeCode folds aliases and region tags`() {
        assertEquals("ko", TrackLabels.normalizeCode("kor"))
        assertEquals("ko", TrackLabels.normalizeCode("ko-KR"))
        assertEquals("ja", TrackLabels.normalizeCode("jpn"))
        assertEquals("ja", TrackLabels.normalizeCode("ja-JP"))
        assertEquals("en", TrackLabels.normalizeCode("eng"))
        assertEquals("en", TrackLabels.normalizeCode("en-US"))
        assertEquals("ko", TrackLabels.normalizeCode("kr"))
        assertNull(TrackLabels.normalizeCode("und"))
        assertNull(TrackLabels.normalizeCode(""))
        assertNull(TrackLabels.normalizeCode(null))
    }

    @Test
    fun `names without a language suffix infer nothing`() {
        assertNull(TrackLabels.languageFromFilename("name.srt"))
        assertNull(TrackLabels.languageFromFilename("Movie.2024.srt"))
        assertNull(TrackLabels.languageFromFilename("name.und.srt"))
        assertNull(TrackLabels.languageFromFilename(null))
    }

    @Test
    fun `ordinary English filenames are not read as ISO codes`() {
        assertNull(TrackLabels.languageFromFilename("No_Game_No_Life.srt"))
        assertNull(TrackLabels.languageFromFilename("My_Dress-Up_Darling.srt"))
        assertNull(TrackLabels.languageFromFilename("Is_It_Wrong.srt"))
        assertNull(TrackLabels.languageFromFilename("To-Your-Eternity.srt"))
        assertNull(TrackLabels.languageFromFilename("It.forced.srt"))
        assertNull(TrackLabels.languageFromFilename("Dr.Stone.No-Sub.srt"))
        assertNull(TrackLabels.languageFromFilename("/cache/subtitles/Dr.Stone.No-Sub.srt"))
    }

    @Test
    fun `the basename carries the language suffix and region tags are accepted`() {
        assertEquals("en", TrackLabels.languageFromFilename("/cache/subtitles/name.en.srt"))
        assertEquals("pt", TrackLabels.languageFromFilename("name.pt-BR.srt"))
        assertEquals("pt", TrackLabels.languageFromFilename("name.pt-br.srt"))
        assertEquals("zh", TrackLabels.languageFromFilename("name.zh-Hant.srt"))
    }

    @Test
    fun `release aliases also name tracks`() {
        assertEquals("한국어", TrackLabels.koreanName("kr"))
        assertEquals("일본어", TrackLabels.koreanName("jp"))
        assertEquals("영어", TrackLabels.koreanName("ENG"))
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
