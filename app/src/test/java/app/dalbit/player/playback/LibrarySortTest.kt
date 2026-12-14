package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortTest {
    private data class Entry(val name: String, val size: Long = 0L)

    private fun folderSorted(folders: List<Entry>, videos: List<Entry>, spec: FolderSortSpec): SortedFolderEntries<Entry> =
        sortFolderEntries(folders, videos, spec, nameOf = { it.name }, sizeOf = { it.size })

    private fun media(key: String, name: String, thumbnailPath: String? = null) =
        RecentMedia(key = key, uri = "content://$key", name = name, thumbnailPath = thumbnailPath)

    private val titleOf: (RecentMedia) -> String = { it.name.substringBeforeLast('.', it.name) }

    @Test
    fun `tapping the selected key flips and another key starts at its default`() {
        val folder = FolderSortSpec(FolderSort.Name, SortDirection.Ascending)
        assertEquals(FolderSortSpec(FolderSort.Name, SortDirection.Descending), folder.select(FolderSort.Name))
        assertEquals(FolderSortSpec(FolderSort.Size, SortDirection.Descending), folder.select(FolderSort.Size))

        val recent = RecentSortSpec(RecentOrder.Recent, SortDirection.Descending)
        assertEquals(RecentSortSpec(RecentOrder.Recent, SortDirection.Ascending), recent.select(RecentOrder.Recent))
        assertEquals(RecentSortSpec(RecentOrder.Name, SortDirection.Ascending), recent.select(RecentOrder.Name))
    }

    @Test
    fun `name sorting orders folders and videos naturally in both directions`() {
        val folders = listOf(Entry("10"), Entry("2"))
        val videos = listOf(Entry("10.mkv"), Entry("2.mkv"))

        val ascending = folderSorted(folders, videos, FolderSortSpec(FolderSort.Name, SortDirection.Ascending))
        assertEquals(listOf("2", "10"), ascending.folders.map { it.name })
        assertEquals(listOf("2.mkv", "10.mkv"), ascending.videos.map { it.name })

        val descending = folderSorted(folders, videos, FolderSortSpec(FolderSort.Name, SortDirection.Descending))
        assertEquals(listOf("10", "2"), descending.folders.map { it.name })
        assertEquals(listOf("10.mkv", "2.mkv"), descending.videos.map { it.name })
    }

    @Test
    fun `size sorting keeps folders by name and videos by size with a name tiebreak`() {
        val folders = listOf(Entry("10"), Entry("2"))
        val videos = listOf(Entry("a.mkv", 100), Entry("b.mkv", 300), Entry("c.mkv", 100))

        val descending = folderSorted(folders, videos, FolderSortSpec(FolderSort.Size, SortDirection.Descending))
        assertEquals(listOf("2", "10"), descending.folders.map { it.name })
        assertEquals(listOf("b.mkv", "a.mkv", "c.mkv"), descending.videos.map { it.name })

        val ascending = folderSorted(folders, videos, FolderSortSpec(FolderSort.Size, SortDirection.Ascending))
        assertEquals(listOf("2", "10"), ascending.folders.map { it.name })
        assertEquals(listOf("a.mkv", "c.mkv", "b.mkv"), ascending.videos.map { it.name })
    }

    @Test
    fun `recent order keeps newest first and reverses for ascending`() {
        val newestFirst = listOf(media("c", "c.mkv"), media("b", "b.mkv"), media("a", "a.mkv"))
        val descending = sortRecentMedia(newestFirst, RecentSortSpec(RecentOrder.Recent, SortDirection.Descending), titleOf)
        assertEquals(listOf("c", "b", "a"), descending.map { it.key })
        val ascending = sortRecentMedia(newestFirst, RecentSortSpec(RecentOrder.Recent, SortDirection.Ascending), titleOf)
        assertEquals(listOf("a", "b", "c"), ascending.map { it.key })
    }

    @Test
    fun `name order uses the displayed title in both directions`() {
        val recent = listOf(media("a", "ep10.mkv"), media("b", "ep2.mkv"), media("c", "ep1.mkv"))
        val ascending = sortRecentMedia(recent, RecentSortSpec(RecentOrder.Name, SortDirection.Ascending), titleOf)
        assertEquals(listOf("c", "b", "a"), ascending.map { it.key })
        val descending = sortRecentMedia(recent, RecentSortSpec(RecentOrder.Name, SortDirection.Descending), titleOf)
        assertEquals(listOf("a", "b", "c"), descending.map { it.key })
    }

    @Test
    fun `recent ascending drops the hero while name sorting merges the sections`() {
        val active = listOf(media("a", "a.mkv", thumbnailPath = "/thumb/a.jpg"), media("b", "b.mkv"))
        val completed = listOf(media("c", "c.mkv"))

        val newestFirst = arrangeRecent(
            active,
            completed,
            RecentSortSpec(RecentOrder.Recent, SortDirection.Descending),
            titleOf,
        )
        assertEquals("a", newestFirst.hero?.key)
        // Like before: the strip shows the newest active entry only when it is not already the hero.
        assertEquals(null, newestFirst.compactLead)
        assertEquals(listOf("b"), newestFirst.activeGrid.map { it.key })
        assertEquals(listOf("c"), newestFirst.completedGrid.map { it.key })

        val oldestFirst = arrangeRecent(
            active,
            completed,
            RecentSortSpec(RecentOrder.Recent, SortDirection.Ascending),
            titleOf,
        )
        assertEquals(null, oldestFirst.hero)
        assertEquals(null, oldestFirst.compactLead)
        assertEquals(listOf("b", "a"), oldestFirst.activeGrid.map { it.key })
        assertEquals(listOf("c"), oldestFirst.completedGrid.map { it.key })

        val byName = arrangeRecent(active, completed, RecentSortSpec(RecentOrder.Name, SortDirection.Ascending), titleOf)
        assertEquals(null, byName.hero)
        assertEquals(null, byName.compactLead)
        assertEquals(listOf("a", "b", "c"), byName.activeGrid.map { it.key })
        assertEquals(emptyList<String>(), byName.completedGrid.map { it.key })
    }
}
