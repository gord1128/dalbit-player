package app.dalbit.player.ui

import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.ui.library.ParsedMediaDisplay
import app.dalbit.player.ui.library.cardSubtitle
import app.dalbit.player.ui.library.cardTimeBadge
import app.dalbit.player.ui.library.compactEpisodeLabel
import app.dalbit.player.ui.library.displayMediaTitle
import app.dalbit.player.ui.library.heroEyebrow
import app.dalbit.player.ui.library.locationLabel
import app.dalbit.player.ui.library.parseMediaDisplay
import app.dalbit.player.ui.library.serverProtocolLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class ContinueWatchingFormatTest {

    private val smbServer = SmbServer(
        id = "nas-1",
        name = "명건 나스",
        host = "192.0.2.10",
        port = 445,
        share = "share",
        username = "user",
        protocol = FolderProtocol.SMB,
    )

    private val davServer = SmbServer(
        id = "dav-1",
        name = "웹다브",
        host = "nas.local",
        port = 5006,
        share = "video/anime",
        username = "user",
        protocol = FolderProtocol.WEBDAV,
    )

    @Test
    fun `displayMediaTitle strips known video extensions without eating dots in titles`() {
        assertEquals("mono (2025) - S01E02", displayMediaTitle("mono (2025) - S01E02.mkv"))
        assertEquals("Detective.Conan. MV-08 은빛 날개의 마술사", displayMediaTitle("Detective.Conan. MV-08 은빛 날개의 마술사.MP4"))
        assertEquals("1437", displayMediaTitle("1437"))
        assertEquals(".mkv", displayMediaTitle(".mkv"))
    }

    @Test
    fun `locationLabel includes immediate parent folder and combines Season folders`() {
        assertEquals(
            "명건 나스 · mono",
            locationLabel("smb://192.0.2.10/share/43_Anime/mono/S01E01.mkv", listOf(smbServer)),
        )
        assertEquals(
            "명건 나스 · mono (2025) / Season 01",
            locationLabel("smb://192.0.2.10/share/43_Anime/mono%20(2025)%20%5Btvdbid-447925%5D/Season%2001/S01E02.mkv", listOf(smbServer)),
        )
        assertEquals(
            "명건 나스",
            locationLabel("smb://192.0.2.10/share/S01E01.mkv", listOf(smbServer)),
        )
        assertEquals(
            "웹다브 · Conan",
            locationLabel("davs://nas.local:5006/video/anime/Conan/MV-08.mkv", listOf(davServer)),
        )
        assertEquals(
            "이 기기",
            locationLabel("content://com.android.externalstorage.documents/document/primary%3AMovies%2F1437", listOf(smbServer)),
        )
    }

    @Test
    fun `cardTimeBadge prefers remaining minutes and falls back to the total length`() {
        assertEquals("23분 남음", cardTimeBadge(positionSeconds = 31.0, durationSeconds = 1440.0, completed = false))
        assertEquals("1분 미만 남음", cardTimeBadge(positionSeconds = 1400.0, durationSeconds = 1440.0, completed = false))
        assertEquals("24분", cardTimeBadge(positionSeconds = 0.0, durationSeconds = 1440.0, completed = false))
        assertEquals("1시간 10분", cardTimeBadge(positionSeconds = 0.0, durationSeconds = 4200.0, completed = false))
        assertEquals("1시간 남음", cardTimeBadge(positionSeconds = 600.0, durationSeconds = 4200.0, completed = false))
        assertNull(cardTimeBadge(positionSeconds = 0.0, durationSeconds = null, completed = false))
        assertNull(cardTimeBadge(positionSeconds = 300.0, durationSeconds = 1440.0, completed = true))
    }

    @Test
    fun `compactEpisodeLabel drops the season-folder prefix`() {
        assertEquals("S01E02", compactEpisodeLabel("Season 01 · S01E02"))
        assertEquals("E03", compactEpisodeLabel("E03"))
    }

    @Test
    fun `cardSubtitle keeps the episode and server name without times or a repeated season`() {
        assertEquals(
            "S01E02 · 명건 나스",
            cardSubtitle(
                "명건 나스 · mono (2025) / Season 01",
                ParsedMediaDisplay("mono (2025)", "Season 01 · S01E02"),
            ),
        )
        assertEquals(
            "S01E01 · 명건 나스",
            cardSubtitle("명건 나스 · 봇치 더 록", ParsedMediaDisplay("봇치 더 록", "S01E01")),
        )
        assertEquals(
            "이 기기",
            cardSubtitle("이 기기", ParsedMediaDisplay("S01E01", null)),
        )
        assertEquals(
            "명건 나스 · Conan",
            cardSubtitle("명건 나스 · Conan", ParsedMediaDisplay("Detective.Conan. MV-08 은빛 날개의 마술사", null)),
        )
    }

    @Test
    fun `heroEyebrow never repeats the play button wording`() {
        assertEquals("최근 시청 · S01E02", heroEyebrow(completed = false, episodeLabel = "Season 01 · S01E02"))
        assertEquals("최근 시청", heroEyebrow(completed = false, episodeLabel = null))
        assertEquals("다시 보기", heroEyebrow(completed = true, episodeLabel = null))
    }

    @Test
    fun `serverProtocolLabel hides hosts from the sidebar subtitle`() {
        assertEquals("SMB", serverProtocolLabel(smbServer))
        assertEquals("WebDAV", serverProtocolLabel(davServer))
    }

    @Test
    fun parseMediaDisplayExtractsSeriesAndEpisode() {
        assertEquals(
            ParsedMediaDisplay("봇치 더 록", "S01E01"),
            parseMediaDisplay("S01E01.mkv", "명건 나스 · 봇치 더 록"),
        )
        assertEquals(
            ParsedMediaDisplay("블리치", "S01E74"),
            parseMediaDisplay("S01E74.mkv", "명건 나스 · 블리치"),
        )
        assertEquals(
            ParsedMediaDisplay("S01E01", null),
            parseMediaDisplay("S01E01.mkv", "명건 나스"),
        )
        assertEquals(
            ParsedMediaDisplay("mono (2025)", "S01E02"),
            parseMediaDisplay("mono (2025) - S01E02.mkv", "명건 나스 · mono (2025)"),
        )
        assertEquals(
            ParsedMediaDisplay("Detective.Conan. MV-08 은빛 날개의 마술사", null),
            parseMediaDisplay("Detective.Conan. MV-08 은빛 날개의 마술사.mkv", "명건 나스 · Conan"),
        )
        assertEquals(
            ParsedMediaDisplay("1437", null),
            parseMediaDisplay("1437", "이 기기"),
        )
    }
}
