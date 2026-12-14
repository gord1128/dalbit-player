package app.dalbit.player.ui

import app.dalbit.player.net.SmbEntry
import app.dalbit.player.playback.RecentMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NasBrowserFormatTest {

    private fun candidate(progress: RecentMedia?, completed: Int, total: Int = 12) =
        FolderResumeCandidate(
            entry = SmbEntry("S01E02.mkv", isDirectory = false, size = 100),
            progress = progress,
            completedCount = completed,
            totalCount = total,
        )

    @Test
    fun `breadcrumb keeps every step up to four`() {
        val steps = listOf("명건 나스", "mono", "Season 01")
        val crumbs = collapseBreadcrumbSteps(steps)
        assertEquals(steps, crumbs.map { it.label })
        assertEquals(listOf(0, 1, 2), crumbs.map { it.index })
    }

    @Test
    fun `breadcrumb collapses the middle past four steps`() {
        val steps = listOf("명건 나스", "Fandom", "43_Anime", "01_Anime_Series", "mono", "Season 01 (2025)")
        val crumbs = collapseBreadcrumbSteps(steps)
        assertEquals(listOf("명건 나스", "…", "mono", "Season 01 (2025)"), crumbs.map { it.label })
        assertEquals(listOf(0, null, 4, 5), crumbs.map { it.index })
    }

    @Test
    fun `resume headline counts finished episodes only`() {
        val started = RecentMedia("k", "u", "S01E02.mkv", 31.0, 1440.0)
        assertEquals("이어서 보기 · 3/12화 시청", folderResumeHeadline(candidate(started, 3), "S01E02"))
        // No episode finished yet: name the episode instead of printing "0/12화 시청".
        assertEquals("12화 중 S01E02 이어 보기", folderResumeHeadline(candidate(started, 0), "S01E02"))
        assertEquals("다음 화 보기 · 4/12화 시청", folderResumeHeadline(candidate(null, 4), "S01E05"))
    }

    @Test
    fun `inline progress skips missing duration and boundaries`() {
        assertNull(inlineProgressFraction(10.0, null))
        assertNull(inlineProgressFraction(10.0, 0.0))
        assertNull(inlineProgressFraction(0.0, 100.0))
        assertNull(inlineProgressFraction(100.0, 100.0))
        assertEquals(0.5, inlineProgressFraction(50.0, 100.0)!!, 0.0)
    }

    @Test
    fun `container label mirrors the stripped extension`() {
        assertEquals("MKV", containerLabel("S01E02.mkv"))
        assertEquals("MP4", containerLabel("movie.mp4"))
        assertEquals("", containerLabel("readme.txt"))
        assertEquals("", containerLabel("movie"))
    }

    @Test
    fun `folder count omits empty parts`() {
        assertEquals("폴더 43개", folderCountLabel(0, 43))
        assertEquals("영상 12개", folderCountLabel(12, 0))
        assertEquals("영상 12개 · 폴더 3개", folderCountLabel(12, 3))
        assertEquals("", folderCountLabel(0, 0))
    }

    @Test
    fun `candidate resumes a started episode even with no completed ones`() {
        val videos = listOf(
            SmbEntry("ep01.mkv", isDirectory = false, size = 1),
            SmbEntry("ep02.mkv", isDirectory = false, size = 1),
        )
        val media = RecentMedia("k", "u", "ep02.mkv", 30.0, 1000.0, completed = false, updatedAt = 5L)
        val found = findFolderResumeCandidate(videos) { if (it.name == "ep02.mkv") media else null }
        assertEquals("ep02.mkv", found?.entry?.name)
        assertEquals(0, found?.completedCount)
    }
}
