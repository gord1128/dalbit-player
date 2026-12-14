package app.dalbit.player.playback

/** Which way one sort key's list reads. */
enum class SortDirection { Ascending, Descending }

/** Local folder listing sort; [defaultDirection] is picked when the key is first selected. */
enum class FolderSort(val label: String, val defaultDirection: SortDirection) {
    Name("이름", SortDirection.Ascending),
    Size("크기", SortDirection.Descending),
}

/** Continue Watching sort; [defaultDirection] is picked when the key is first selected. */
enum class RecentOrder(val label: String, val defaultDirection: SortDirection) {
    Recent("최근", SortDirection.Descending),
    Name("이름", SortDirection.Ascending),
}

fun SortDirection.flipped(): SortDirection =
    if (this == SortDirection.Ascending) SortDirection.Descending else SortDirection.Ascending

/** Saved folder sort; tapping the selected key flips it, another key starts at its default. */
data class FolderSortSpec(val key: FolderSort, val direction: SortDirection) {
    fun select(tapped: FolderSort): FolderSortSpec =
        if (tapped == key) copy(direction = direction.flipped()) else FolderSortSpec(tapped, tapped.defaultDirection)
}

/** Saved Continue Watching sort; same tap rule as [FolderSortSpec.select]. */
data class RecentSortSpec(val key: RecentOrder, val direction: SortDirection) {
    fun select(tapped: RecentOrder): RecentSortSpec =
        if (tapped == key) copy(direction = direction.flipped()) else RecentSortSpec(tapped, tapped.defaultDirection)
}

data class SortedFolderEntries<T>(val folders: List<T>, val videos: List<T>)

/**
 * Folder listing order: folders stay above videos. Name sorts both naturally; Size keeps folders
 * by name and orders videos by size with a natural-name tiebreak.
 */
fun <T> sortFolderEntries(
    folders: List<T>,
    videos: List<T>,
    spec: FolderSortSpec,
    nameOf: (T) -> String,
    sizeOf: (T) -> Long,
): SortedFolderEntries<T> {
    val nameOrder = Comparator<T> { left, right -> VideoFiles.naturalOrder.compare(nameOf(left), nameOf(right)) }
    return when (spec.key) {
        FolderSort.Name -> {
            val order = if (spec.direction == SortDirection.Descending) nameOrder.reversed() else nameOrder
            SortedFolderEntries(folders.sortedWith(order), videos.sortedWith(order))
        }
        FolderSort.Size -> {
            val sizeOrder = Comparator<T> { left, right ->
                if (spec.direction == SortDirection.Descending) sizeOf(right).compareTo(sizeOf(left))
                else sizeOf(left).compareTo(sizeOf(right))
            }
            SortedFolderEntries(folders.sortedWith(nameOrder), videos.sortedWith(sizeOrder.then(nameOrder)))
        }
    }
}

/**
 * Orders [recent] by [spec]: Recent keeps the library's newest-first order (reversed for ascending),
 * Name uses [titleOf] in natural order (reversed for descending).
 */
fun sortRecentMedia(
    recent: List<RecentMedia>,
    spec: RecentSortSpec,
    titleOf: (RecentMedia) -> String,
): List<RecentMedia> = when (spec.key) {
    RecentOrder.Recent -> if (spec.direction == SortDirection.Descending) recent else recent.reversed()
    RecentOrder.Name -> {
        val order = Comparator<RecentMedia> { left, right ->
            VideoFiles.naturalOrder.compare(titleOf(left), titleOf(right))
        }
        recent.sortedWith(if (spec.direction == SortDirection.Descending) order.reversed() else order)
    }
}

/** Rows the Continue Watching pane renders: an optional hero, resume strip, then the grids. */
data class RecentLayout(
    val hero: RecentMedia?,
    val compactLead: RecentMedia?,
    val activeGrid: List<RecentMedia>,
    val completedGrid: List<RecentMedia>,
)

/**
 * Display rows for one sort choice. [active] and [completed] are already partitioned in display
 * order. Only the default newest-first Recent order keeps the hero and resume strip; name sorting
 * is one grid with no completed section.
 */
fun arrangeRecent(
    active: List<RecentMedia>,
    completed: List<RecentMedia>,
    spec: RecentSortSpec,
    titleOf: (RecentMedia) -> String,
): RecentLayout {
    if (spec.key == RecentOrder.Name) {
        return RecentLayout(
            hero = null,
            compactLead = null,
            activeGrid = sortRecentMedia(active + completed, spec, titleOf),
            completedGrid = emptyList(),
        )
    }
    val sortedActive = sortRecentMedia(active, spec, titleOf)
    val sortedCompleted = sortRecentMedia(completed, spec, titleOf)
    val newestFirst = spec.direction == SortDirection.Descending
    // Never a giant empty placeholder as a hero: pick the newest entry with a real video frame.
    val hero = if (newestFirst) {
        sortedActive.firstOrNull { !it.thumbnailPath.isNullOrBlank() }
            ?: sortedCompleted.firstOrNull { !it.thumbnailPath.isNullOrBlank() }
    } else {
        null
    }
    val compactLead = if (newestFirst) sortedActive.firstOrNull()?.takeIf { it != hero } else null
    return RecentLayout(
        hero = hero,
        compactLead = compactLead,
        activeGrid = sortedActive.filter { it != hero && it != compactLead },
        completedGrid = sortedCompleted.filter { it != hero },
    )
}
