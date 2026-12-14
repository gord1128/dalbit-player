package app.dalbit.player.ui

import app.dalbit.player.net.SmbEntry
import app.dalbit.player.playback.MediaChapter
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.ui.components.chapterTitleAt
import app.dalbit.player.ui.library.partitionContinueWatching
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MacroDesignLogicTest {

    @Test
    fun `chapterTitleAt resolves active non-blank chapter title`() {
        val chapters = listOf(
            MediaChapter("Cold Open", 0.0),
            MediaChapter("  ", 90.0),
            MediaChapter("Main Part", 180.0),
        )
        assertNull(chapterTitleAt(emptyList(), 10.0))
        assertEquals("Cold Open", chapterTitleAt(chapters, 0.0))
        assertEquals("Cold Open", chapterTitleAt(chapters, 45.0))
        assertNull(chapterTitleAt(chapters, 120.0))
        assertEquals("Main Part", chapterTitleAt(chapters, 180.0))
        assertEquals("Main Part", chapterTitleAt(chapters, 500.0))
    }

    @Test
    fun `partitionContinueWatching separates active and completed items and filters by query`() {
        val active1 = RecentMedia("k1", "smb://nas/a/ep05.mkv", "ep05.mkv", 120.0, 1400.0, false, updatedAt = 500L)
        val done1 = RecentMedia("k2", "smb://nas/a/ep04.mkv", "ep04.mkv", 1400.0, 1400.0, true, updatedAt = 600L)
        val active2 = RecentMedia("k3", "smb://nas/b/movie.mkv", "movie.mkv", 45.0, 3600.0, false, updatedAt = 400L)

        val all = partitionContinueWatching(listOf(done1, active1, active2), "")
        assertEquals(active1, all.lead)
        assertEquals(listOf(active2), all.activeRest)
        assertEquals(listOf(done1), all.completed)

        val onlyCompleted = partitionContinueWatching(listOf(done1), "")
        assertEquals(done1, onlyCompleted.lead)
        assertEquals(emptyList<RecentMedia>(), onlyCompleted.activeRest)
        assertEquals(emptyList<RecentMedia>(), onlyCompleted.completed)

        val filtered = partitionContinueWatching(listOf(done1, active1, active2), "movie")
        assertEquals(active2, filtered.lead)
        assertEquals(emptyList<RecentMedia>(), filtered.activeRest)
        assertEquals(emptyList<RecentMedia>(), filtered.completed)
    }

    @Test
    fun `findFolderResumeCandidate prefers in-progress then next unwatched after last completed`() {
        val videos = listOf(
            SmbEntry("ep01.mkv", isDirectory = false, size = 100),
            SmbEntry("ep02.mkv", isDirectory = false, size = 100),
            SmbEntry("ep03.mkv", isDirectory = false, size = 100),
        )
        assertNull(findFolderResumeCandidate(videos) { null })

        val map1 = mapOf(
            "ep01.mkv" to RecentMedia("1", "u1", "ep01.mkv", 1400.0, 1400.0, completed = true, updatedAt = 10L),
            "ep02.mkv" to RecentMedia("2", "u2", "ep02.mkv", 300.0, 1400.0, completed = false, updatedAt = 20L),
        )
        val c1 = findFolderResumeCandidate(videos) { map1[it.name] }
        assertEquals("ep02.mkv", c1?.entry?.name)
        // Only the finished episode counts as watched; the started one does not.
        assertEquals(1, c1?.completedCount)
        assertEquals(3, c1?.totalCount)

        val map2 = mapOf(
            "ep01.mkv" to RecentMedia("1", "u1", "ep01.mkv", 1400.0, 1400.0, completed = true, updatedAt = 10L),
            "ep02.mkv" to RecentMedia("2", "u2", "ep02.mkv", 1400.0, 1400.0, completed = true, updatedAt = 20L),
        )
        val c2 = findFolderResumeCandidate(videos) { map2[it.name] }
        assertEquals("ep03.mkv", c2?.entry?.name)
        assertEquals(2, c2?.completedCount)
        assertEquals(3, c2?.totalCount)

        val allDone = map2 + ("ep03.mkv" to RecentMedia("3", "u3", "ep03.mkv", 1400.0, 1400.0, completed = true, updatedAt = 30L))
        assertNull(findFolderResumeCandidate(videos) { allDone[it.name] })

        val ep = RecentMedia("e1", "smb://nas/mono/S01E01.mkv", "S01E01.mkv", 60.0, 1400.0, false, updatedAt = 700L)
        val parsedMatch = partitionContinueWatching(listOf(ep), "봇치") { "명건 나스 · 봇치 더 록" }
        assertEquals(ep, parsedMatch.lead)
    }
}
