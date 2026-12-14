package app.dalbit.player.ui

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.dalbit.player.R
import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.data.uriFor
import app.dalbit.player.net.SmbEntry
import app.dalbit.player.playback.FolderSort
import app.dalbit.player.playback.FolderSortSpec
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.playback.VideoFiles
import app.dalbit.player.playback.sortFolderEntries
import app.dalbit.player.ui.components.ControlCapsule
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.components.DangerPillButton
import app.dalbit.player.ui.components.EmptyState
import app.dalbit.player.ui.components.GroupDivider
import app.dalbit.player.ui.components.GroupedSection
import app.dalbit.player.ui.components.InlineSearchField
import app.dalbit.player.ui.components.ListDivider
import app.dalbit.player.ui.components.LocalLibraryBackdrop
import app.dalbit.player.ui.components.PrimaryPillButton
import app.dalbit.player.ui.components.SecondaryPillButton
import app.dalbit.player.ui.components.SegmentedChoice
import app.dalbit.player.ui.components.SortSegmentedChoice
import app.dalbit.player.ui.components.dalbitFocusRing
import app.dalbit.player.ui.components.liquidGlass
import app.dalbit.player.ui.library.displayMediaTitle
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.TimecodeStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private fun FolderProtocol.label(): String = when (this) {
    FolderProtocol.SMB -> "SMB"
    FolderProtocol.WEBDAV -> "WebDAV"
}

private fun FolderProtocol.description(): String = when (this) {
    FolderProtocol.SMB -> "Windows·맥 공유 폴더, NAS"
    FolderProtocol.WEBDAV -> "NAS·클라우드 웹 폴더, HTTPS 지원"
}

private fun defaultPort(protocol: FolderProtocol, secure: Boolean): Int = when (protocol) {
    FolderProtocol.SMB -> 445
    FolderProtocol.WEBDAV -> if (secure) 5006 else 5005
}

private fun formatDate(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMillis))

// Network folder browser pane and dialogs (mocks browser, browser-error, dialog, trust, delete-confirm).

/** Second line of the sidebar folder entry: "SMB · host[:port]" or "WebDAV · host:port". */
fun SmbServer.locationLabel(): String = when (protocol) {
    FolderProtocol.SMB -> if (port == 445) "SMB · $host" else "SMB · $host:$port"
    FolderProtocol.WEBDAV -> "WebDAV · $host:$port"
}

/** Fixed status column width so the header and the rows line up. */
private val BrowserStatusWidth = 120.dp

internal data class FolderResumeCandidate(
    val entry: SmbEntry,
    val progress: RecentMedia?,
    /** Episodes played to the end; a merely started episode is not counted as watched. */
    val completedCount: Int,
    val totalCount: Int,
)

/** One breadcrumb slot: [index] is the step it navigates to, null for the collapsed "…" marker. */
internal data class BreadcrumbStep(val label: String, val index: Int?)

/**
 * Keeps the first step and the two deepest ones; a path longer than four steps collapses its
 * middle into a single "…" so the current folder stays readable.
 */
internal fun collapseBreadcrumbSteps(steps: List<String>): List<BreadcrumbStep> {
    if (steps.size <= 4) return steps.mapIndexed { index, label -> BreadcrumbStep(label, index) }
    return listOf(
        BreadcrumbStep(steps.first(), 0),
        BreadcrumbStep("…", null),
        BreadcrumbStep(steps[steps.lastIndex - 1], steps.lastIndex - 1),
        BreadcrumbStep(steps.last(), steps.lastIndex),
    )
}

/** True when [candidate] points at an episode that was started but not finished. */
internal fun FolderResumeCandidate.isResuming(): Boolean {
    val media = progress ?: return false
    return !media.completed && media.positionSeconds > 0.0
}

/**
 * Banner headline: the finished-episode count when any episode is done, otherwise the episode the
 * banner would resume, so "0/12화 시청" never appears.
 */
internal fun folderResumeHeadline(candidate: FolderResumeCandidate, title: String): String {
    if (candidate.completedCount > 0) {
        val header = if (candidate.isResuming()) "이어서 보기" else "다음 화 보기"
        return "$header · ${candidate.completedCount}/${candidate.totalCount}화 시청"
    }
    return "${candidate.totalCount}화 중 $title 이어 보기"
}

/** Inline progress for a started episode, or null when there is nothing to show. */
internal fun inlineProgressFraction(positionSeconds: Double, durationSeconds: Double?): Double? {
    if (durationSeconds == null || durationSeconds <= 0.0) return null
    if (positionSeconds <= 0.0 || positionSeconds >= durationSeconds) return null
    return positionSeconds / durationSeconds
}

/**
 * Finds the best episode to resume in a naturally ordered folder listing: the most recently updated
 * in-progress episode, or else the first unwatched episode right after the last completed one.
 */
internal fun findFolderResumeCandidate(
    videos: List<SmbEntry>,
    progressFor: (SmbEntry) -> RecentMedia?,
): FolderResumeCandidate? {
    if (videos.isEmpty()) return null
    val progressList = videos.map { it to progressFor(it) }
    val completedCount = progressList.count { (_, media) -> media?.completed == true }
    val anyProgress = progressList.any { (_, media) ->
        media != null && (media.completed || media.positionSeconds > 0.0)
    }
    if (!anyProgress) return null
    val inProgress = progressList
        .filter { (_, media) -> media != null && !media.completed && media.positionSeconds > 0.0 }
        .maxByOrNull { (_, media) -> media!!.updatedAt }
    if (inProgress != null) {
        return FolderResumeCandidate(inProgress.first, inProgress.second, completedCount, videos.size)
    }
    val lastCompletedIndex = progressList.indexOfLast { (_, media) -> media?.completed == true }
    if (lastCompletedIndex < 0) return null
    val nextUnwatched = (lastCompletedIndex + 1 until progressList.size)
        .asSequence()
        .map { progressList[it] }
        .firstOrNull { (_, media) -> media == null || (!media.completed && media.positionSeconds <= 0.0) }
        ?: return null
    return FolderResumeCandidate(nextUnwatched.first, nextUnwatched.second, completedCount, videos.size)
}

/**
 * The shell's body while a network folder is open (sidebar excluded): a path line with the back
 * button and the local sort choice, then one list of folders and videos, then a count line.
 */
@Composable
fun NasBrowserPane(
    browser: NasBrowserState,
    pinned: Boolean,
    folderSort: FolderSortSpec = FolderSortSpec(FolderSort.Name, FolderSort.Name.defaultDirection),
    onSelectFolderSort: (FolderSortSpec) -> Unit = {},
    onGoUp: () -> Unit,
    onTogglePin: () -> Unit,
    onOpenPath: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenVideo: (Uri, String) -> Unit,
    onRetry: () -> Unit,
    onEditServer: () -> Unit,
    progressFor: (Uri) -> RecentMedia?,
    modifier: Modifier = Modifier,
) {
    val error = browser.error
    var searchOpen by remember(browser.server.id, browser.path) { mutableStateOf(false) }
    var searchQuery by remember(browser.server.id, browser.path) { mutableStateOf("") }
    var unwatchedOnly by remember(browser.server.id, browser.path) { mutableStateOf(false) }
    val searchFocusRequester = remember(browser.server.id, browser.path) { FocusRequester() }
    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocusRequester.requestFocus()
    }
    val steps = remember(browser.server.name, browser.path) {
        listOf(browser.server.name) + browser.path.split('/').filter { it.isNotEmpty() }
    }
    val subtitles = remember(browser.entries) { subtitleLabels(browser.entries) }
    val folders = remember(browser.entries) { browser.entries.filter { it.isDirectory } }
    val videos = remember(browser.entries) {
        browser.entries.filter { !it.isDirectory && subtitleExtension(it.name) == null }
    }
    // Folders report no size, so 크기 only reorders videos; without two sized videos the choice is dead.
    val sizedVideos = remember(videos) { videos.count { it.size > 0 } }
    val sortOptions = remember(sizedVideos) {
        if (sizedVideos >= 2) FolderSort.entries.toList() else listOf(FolderSort.Name)
    }
    // A saved 크기 choice stays saved while only 이름 is offered; it is not rewritten unless tapped.
    val shownFolderSort = if (sortOptions.contains(folderSort.key)) {
        folderSort
    } else {
        FolderSortSpec(FolderSort.Name, FolderSort.Name.defaultDirection)
    }
    // The server listing itself is never requested again; only the local order changes.
    val sortedEntries = remember(folders, videos, shownFolderSort) {
        sortFolderEntries(folders, videos, shownFolderSort, nameOf = { it.name }, sizeOf = { it.size })
    }
    val orderedFolders = sortedEntries.folders
    val orderedVideos = sortedEntries.videos
    val naturalVideos = remember(videos) {
        videos.sortedWith(compareBy(VideoFiles.naturalOrder) { it.name })
    }
    val resumeCandidate = findFolderResumeCandidate(naturalVideos) { entry ->
        progressFor(browser.entryUri(entry))
    }
    val hasWatched = naturalVideos.any { progressFor(browser.entryUri(it)) != null }
    val trimmedQuery = if (searchOpen) searchQuery.trim() else ""
    val visibleFolders = remember(orderedFolders, trimmedQuery) {
        if (trimmedQuery.isEmpty()) orderedFolders
        else orderedFolders.filter { it.name.contains(trimmedQuery, ignoreCase = true) }
    }
    val visibleVideos = orderedVideos.filter { entry ->
        val matchesQuery = trimmedQuery.isEmpty() ||
            entry.name.contains(trimmedQuery, ignoreCase = true) ||
            displayMediaTitle(entry.name).contains(trimmedQuery, ignoreCase = true)
        val matchesUnwatched = !unwatchedOnly || progressFor(browser.entryUri(entry))?.completed != true
        matchesQuery && matchesUnwatched
    }
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val horizontal = if (maxWidth >= 600.dp) 40.dp else 24.dp
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = horizontal, vertical = 24.dp)) {
        BrowserPathRow(
            steps = steps,
            showBack = browser.path.isNotEmpty(),
            backEnabled = !browser.loading,
            sort = shownFolderSort,
            sortOptions = sortOptions,
            showSort = error == null && (folders.size >= 2 || videos.size >= 2),
            showSearch = error == null && browser.entries.isNotEmpty(),
            searchOpen = searchOpen,
            pinned = pinned,
            onGoUp = onGoUp,
            // Flip relative to what is shown: a saved 크기 shows as 이름 in folders without sizes.
            onSort = { onSelectFolderSort(shownFolderSort.select(it)) },
            onToggleSearch = {
                if (searchOpen) {
                    searchQuery = ""
                    unwatchedOnly = false
                    searchOpen = false
                } else {
                    searchOpen = true
                }
            },
            onTogglePin = onTogglePin,
            // Step 0 is the server (share root); step i is the first i path segments.
            onStep = { index ->
                onOpenPath(if (index == 0) "" else steps.take(index + 1).drop(1).joinToString("/"))
            },
            navEnabled = !browser.loading,
        )
        if (searchOpen && error == null && browser.entries.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InlineSearchField(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "이 폴더에서 검색",
                    onClose = {
                        searchQuery = ""
                        unwatchedOnly = false
                        searchOpen = false
                    },
                    focusRequester = searchFocusRequester,
                    modifier = Modifier.weight(1f),
                )
                if (hasWatched && videos.isNotEmpty()) {
                    UnwatchedFilterPill(
                        selected = unwatchedOnly,
                        onClick = { unwatchedOnly = !unwatchedOnly },
                    )
                }
            }
        }
        when {
            browser.loading -> Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                repeat(5) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(
                            Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow),
                        )
                        Box(
                            Modifier
                                .fillMaxWidth(0.45f)
                                .height(14.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow),
                        )
                    }
                    ListDivider()
                }
            }

            error != null -> EmptyState(
                title = "${browser.server.name}에 연결할 수 없습니다",
                body = "같은 네트워크에 있는지, 주소와 비밀번호가 맞는지 확인하세요.",
                detail = error,
                modifier = Modifier.padding(top = 120.dp),
                actions = {
                    PrimaryPillButton("다시 시도", onRetry)
                    SecondaryPillButton("폴더 편집", onEditServer)
                },
            )

            folders.isEmpty() && videos.isEmpty() -> EmptyState(
                title = "영상이 없습니다",
                body = "이 폴더에는 재생할 수 있는 영상이 없습니다.",
                modifier = Modifier.padding(top = 120.dp),
            )

            visibleFolders.isEmpty() && visibleVideos.isEmpty() -> EmptyState(
                title = "일치하는 항목이 없습니다",
                body = "검색어나 필터를 바꾸어 다시 확인하세요.",
                modifier = Modifier.padding(top = 80.dp),
                actions = {
                    SecondaryPillButton(
                        text = "필터 초기화",
                        onClick = {
                            searchQuery = ""
                            unwatchedOnly = false
                        },
                    )
                },
            )

            else -> {
                if (resumeCandidate != null && !searchOpen && !unwatchedOnly) {
                    Spacer(Modifier.height(10.dp))
                    FolderResumeBanner(
                        candidate = resumeCandidate,
                        onOpen = {
                            val target = resumeCandidate.entry
                            onOpenVideo(browser.entryUri(target), target.name)
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                }
                BrowserListHeader(showStatus = visibleVideos.isNotEmpty())
                // Keyed rows keep the old first row in view after a re-sort; show the new order from its top.
                val listState = rememberLazyListState()
                LaunchedEffect(shownFolderSort, trimmedQuery, unwatchedOnly) { listState.scrollToItem(0) }
                // A pure episode folder needs no repeated clapperboard: its tnum index is the marker.
                val pureVideoList = visibleFolders.isEmpty()
                LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(visibleFolders, key = { "d:${it.name}" }) { entry ->
                        BrowserRow(
                            icon = R.drawable.ic_folder,
                            name = entry.name,
                            onClick = { onOpenFolder(entry.name) },
                        )
                    }
                    itemsIndexed(visibleVideos, key = { _, entry -> "f:${entry.name}" }) { index, entry ->
                        val uri = browser.entryUri(entry)
                        val media = progressFor(uri)
                        val completed = media?.completed == true
                        BrowserRow(
                            icon = if (pureVideoList) null else R.drawable.ic_movie,
                            indexLabel = if (pureVideoList) "%02d".format(Locale.US, index + 1) else null,
                            name = displayMediaTitle(entry.name),
                            titleColor = if (completed) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            onClick = { onOpenVideo(uri, entry.name) },
                            meta = videoMeta(
                                entry.size,
                                containerLabel(entry.name),
                                subtitles[nameWithoutExtension(entry.name).lowercase(Locale.ROOT)],
                            ),
                            progressFraction = if (completed) {
                                null
                            } else {
                                inlineProgressFraction(media?.positionSeconds ?: 0.0, media?.durationSeconds)
                            },
                            status = { BrowserVideoStatus(media) },
                        )
                    }
                }
                Text(
                    text = folderCountLabel(visibleVideos.size, visibleFolders.size),
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 12.dp, top = 12.dp),
                )
            }
        }
        }
    }
}

/** The URI of one listing entry inside the open folder (share + relative path). */
private fun NasBrowserState.entryUri(entry: SmbEntry): Uri =
    server.uriFor(if (path.isEmpty()) entry.name else "$path/${entry.name}")

@Composable
private fun BrowserPathRow(
    steps: List<String>,
    showBack: Boolean,
    backEnabled: Boolean,
    sort: FolderSortSpec,
    sortOptions: List<FolderSort>,
    showSort: Boolean,
    showSearch: Boolean,
    searchOpen: Boolean,
    pinned: Boolean,
    onGoUp: () -> Unit,
    onSort: (FolderSort) -> Unit,
    onToggleSearch: () -> Unit,
    onTogglePin: () -> Unit,
    onStep: (Int) -> Unit,
    navEnabled: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            DalbitIconButton(
                icon = R.drawable.ic_arrow_back,
                contentDescription = "상위 폴더",
                onClick = onGoUp,
                tint = MaterialTheme.colorScheme.secondary,
                enabled = backEnabled,
            )
        }
        // A deep path keeps the current folder (last step) in view.
        val pathScroll = rememberScrollState()
        LaunchedEffect(steps) { pathScroll.scrollTo(pathScroll.maxValue) }
        val crumbs = remember(steps) { collapseBreadcrumbSteps(steps) }
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(pathScroll),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            crumbs.forEachIndexed { position, crumb ->
                if (position > 0) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.size(12.dp),
                    )
                }
                val targetIndex = crumb.index
                val current = targetIndex == steps.lastIndex
                val stepModifier = when {
                    current || targetIndex == null ->
                        Modifier.heightIn(min = 48.dp).padding(horizontal = 6.dp)
                    else -> Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            enabled = navEnabled,
                            role = Role.Button,
                            onClickLabel = "${crumb.label}(으)로 이동",
                        ) { onStep(targetIndex) }
                        .padding(horizontal = 6.dp)
                }
                Box(
                    modifier = stepModifier,
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = crumb.label,
                        color = if (current) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = if (current) {
                            MaterialTheme.typography.titleLarge
                        } else {
                            MaterialTheme.typography.bodyMedium
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (showSearch) {
            DalbitIconButton(
                icon = R.drawable.ic_search,
                contentDescription = if (searchOpen) "검색 닫기" else "폴더 내 검색",
                onClick = onToggleSearch,
                tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
            )
        }
        DalbitIconButton(
            icon = R.drawable.ic_pin,
            contentDescription = if (pinned) "고정 해제" else "폴더 고정",
            onClick = onTogglePin,
            tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        )
        if (showSort) {
            // One option renders as a compact chip; only a real track needs the fixed width.
            val sortWidth = if (LocalDensity.current.fontScale >= 1.25f) 184.dp else 148.dp
            val sortModifier = Modifier.padding(start = 12.dp).then(
                if (sortOptions.size > 1) Modifier.width(sortWidth) else Modifier,
            )
            SortSegmentedChoice(
                options = sortOptions,
                selected = sort.key,
                direction = sort.direction,
                label = { it.label },
                onSelect = onSort,
                modifier = sortModifier,
            )
        }
    }
}

@Composable
private fun UnwatchedFilterPill(selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val backdrop = LocalLibraryBackdrop.current
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .dalbitFocusRing(shape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 34.dp)
                .liquidGlass(
                    backdrop = backdrop,
                    shape = shape,
                    tint = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerLow,
                    blurRadius = 14.dp,
                    refractionHeight = 4.dp,
                    refractionAmount = 10.dp,
                )
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "안 본 화만",
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun FolderResumeBanner(candidate: FolderResumeCandidate, onOpen: () -> Unit) {
    val media = candidate.progress
    val resuming = candidate.isResuming()
    val timeText = if (resuming) {
        val position = media?.positionSeconds ?: 0.0
        val duration = media?.durationSeconds
        if (duration != null && duration > 0.0) {
            "${ControlCapsule.formatTime(position)} / ${ControlCapsule.formatTime(duration)}"
        } else {
            "${ControlCapsule.formatTime(position)}까지"
        }
    } else {
        null
    }
    val progress = if (resuming) {
        inlineProgressFraction(media?.positionSeconds ?: 0.0, media?.durationSeconds)
    } else {
        null
    }
    val title = displayMediaTitle(candidate.entry.name)
    val shape = RoundedCornerShape(10.dp)
    val backdrop = LocalLibraryBackdrop.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(shape)
            .liquidGlass(
                backdrop = backdrop,
                shape = shape,
                tint = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.82f),
                blurRadius = 20.dp,
                refractionHeight = 6.dp,
                refractionAmount = 14.dp,
            )
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(role = Role.Button, onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(DalbitTheme.colors.primaryAction),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_play),
                    contentDescription = null,
                    tint = DalbitTheme.colors.onPrimaryAction,
                    modifier = Modifier.size(18.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = folderResumeHeadline(candidate, title),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (timeText != null) {
                Text(
                    text = timeText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = TimecodeStyle,
                    maxLines = 1,
                )
            }
        }
        if (progress != null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(progress.toFloat())
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
private fun BrowserListHeader(showStatus: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().height(32.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "이름",
            color = DalbitTheme.colors.textTertiary,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.weight(1f),
        )
        if (showStatus) {
            Text(
                text = "상태",
                color = DalbitTheme.colors.textTertiary,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End,
                modifier = Modifier.width(BrowserStatusWidth),
            )
        }
    }
    ListDivider()
}

@Composable
private fun BrowserRow(
    name: String,
    onClick: () -> Unit,
    icon: Int? = null,
    indexLabel: String? = null,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    meta: String? = null,
    progressFraction: Double? = null,
    status: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (indexLabel != null) {
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    text = indexLabel,
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
            }
        } else if (icon != null) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = name,
                color = titleColor,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta != null) {
                Text(
                    text = meta,
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progressFraction != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(progressFraction.toFloat())
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }
        if (status != null) {
            Spacer(Modifier.width(12.dp))
            Box(Modifier.width(BrowserStatusWidth), contentAlignment = Alignment.CenterEnd) { status() }
        }
    }
    ListDivider()
}

/** Completed shows a check and "다 봄"; a started episode shows "12:41까지" in indigo; unseen stays blank. */
@Composable
private fun BrowserVideoStatus(media: RecentMedia?) {
    when {
        media == null || (media.positionSeconds <= 0.0 && !media.completed) -> Unit

        media.completed -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = DalbitTheme.colors.textTertiary,
                modifier = Modifier.size(13.dp),
            )
            Text(
                text = "다 봄",
                color = DalbitTheme.colors.textTertiary,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        else -> Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_play),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(12.dp),
            )
            Text(
                text = "${ControlCapsule.formatTime(media.positionSeconds)}까지",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            )
        }
    }
}

/** "SMI", "ASS", … for a subtitle file name, or null for anything else. */
private fun subtitleExtension(name: String): String? {
    val dot = name.lastIndexOf('.')
    if (dot <= 0 || dot == name.length - 1) return null
    val extension = name.substring(dot + 1).lowercase(Locale.ROOT)
    return if (extension in app.dalbit.player.subtitles.SubtitleMatcher.SUBTITLE_EXTENSIONS) extension.uppercase(Locale.ROOT) else null
}

private fun nameWithoutExtension(name: String): String = name.substringBeforeLast('.', name)

private fun subtitleLabels(entries: List<SmbEntry>): Map<String, String> =
    entries.mapNotNull { entry ->
        val extension = if (entry.isDirectory) null else subtitleExtension(entry.name)
        extension?.let { nameWithoutExtension(entry.name).lowercase(Locale.ROOT) to it }
    }.toMap()

/** Uppercase container ("MKV") that [displayMediaTitle] strips, or "" when the name keeps all of it. */
internal fun containerLabel(name: String): String {
    val title = displayMediaTitle(name)
    if (title == name) return ""
    return name.substring(title.length).trimStart('.').uppercase(Locale.ROOT)
}

/** Footer summary without the "0개" half ("영상 12개 · 폴더 43개" → "폴더 43개"). */
internal fun folderCountLabel(videoCount: Int, folderCount: Int): String = buildList {
    if (videoCount > 0) add("영상 ${videoCount}개")
    if (folderCount > 0) add("폴더 ${folderCount}개")
}.joinToString(" · ")

private fun videoMeta(size: Long, container: String, subtitle: String?): String? {
    val parts = buildList {
        if (size > 0) add(formatFolderSize(size))
        if (container.isNotEmpty()) add(container)
        if (subtitle != null) add("자막 $subtitle")
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun formatFolderSize(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    var value = bytes.toDouble() / 1024.0
    var unit = 0
    while (value >= 1024.0 && unit < 3) {
        value /= 1024.0
        unit++
    }
    return when (unit) {
        0, 1 -> String.format(Locale.US, "%.0f %s", value, if (unit == 0) "KB" else "MB")
        else -> String.format(Locale.US, "%.2f %s", value, if (unit == 2) "GB" else "TB")
    }
}

/**
 * The one window frame (dialog.html/trust.html): a full-screen scrim at .80 with the window
 * centred. Taps on the scrim cancel; taps on the window never reach it because the window
 * composable claims its own area with a pointer node.
 */
@Composable
private fun DalbitDialogScrim(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    // The scrim's tap handler outlives recompositions; it must see whether a save is running now.
    val currentOnDismiss by rememberUpdatedState(onDismissRequest)
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().imePadding(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.8f))
                    .pointerInput(Unit) { detectTapGestures { currentOnDismiss() } },
            )
            Box(
                Modifier.pointerInput(Unit) {
                    awaitEachGesture { awaitFirstDown(requireUnconsumed = false) }
                },
            ) {
                content()
            }
        }
    }
}

/** Add or edit a folder: the old dialog's validation and port rules in the mock's filled layout. */
@Composable
fun NetworkFolderDialog(
    initial: SmbServer?,
    saving: Boolean,
    saveVersion: Long,
    saveError: String?,
    onSave: (SmbServer, CharArray?) -> Unit,
    onDismiss: () -> Unit,
    onDismissSaveError: () -> Unit,
) {
    var protocol by remember(initial) { mutableStateOf(initial?.protocol ?: FolderProtocol.SMB) }
    var secure by remember(initial) { mutableStateOf(initial?.secure ?: true) }
    var name by remember(initial) { mutableStateOf(initial?.name.orEmpty()) }
    var host by remember(initial) { mutableStateOf(initial?.host.orEmpty()) }
    var port by remember(initial) { mutableStateOf((initial?.port ?: 445).toString()) }
    var share by remember(initial) {
        mutableStateOf(initial?.takeIf { it.protocol == FolderProtocol.SMB }?.share.orEmpty())
    }
    var path by remember(initial) {
        mutableStateOf(initial?.takeIf { it.protocol == FolderProtocol.WEBDAV }?.share.orEmpty())
    }
    var username by remember(initial) { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember(initial) { mutableStateOf("") }
    var passwordVisible by remember(initial) { mutableStateOf(false) }
    var submitAttempted by remember(initial) { mutableStateOf(false) }

    val portValue = port.toIntOrNull()
    val portValid = portValue != null && portValue in 1..65535
    val hostMissing = host.isBlank()
    val shareMissing = protocol == FolderProtocol.SMB && share.isBlank()
    val passwordMissing = initial == null && password.isEmpty()
    val portDirty = port != (initial?.port ?: 445).toString()
    val portError = (submitAttempted || portDirty) && !portValid

    fun selectProtocol(next: FolderProtocol) {
        if (next == protocol) return
        // Only a still-default port follows the protocol switch; a port the user typed stays.
        if (port.isBlank() || port == defaultPort(protocol, secure).toString()) {
            port = defaultPort(next, secure).toString()
        }
        protocol = next
    }

    fun selectSecure(next: Boolean) {
        if (next == secure) return
        if (port.isBlank() || port == defaultPort(FolderProtocol.WEBDAV, secure).toString()) {
            port = defaultPort(FolderProtocol.WEBDAV, next).toString()
        }
        secure = next
    }

    fun close() {
        onDismissSaveError()
        onDismiss()
    }

    // A successful save bumps the version; the dialog closes itself once that lands.
    val openedAtVersion = remember { saveVersion }
    LaunchedEffect(saveVersion) {
        if (saveVersion != openedAtVersion) close()
    }

    DalbitDialogScrim(onDismissRequest = { if (!saving) close() }) {
        Surface(
            modifier = Modifier.padding(24.dp).widthIn(max = 560.dp).fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = if (initial == null) "네트워크 폴더 추가" else "네트워크 폴더 편집",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp),
                )
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SegmentedChoice(
                            options = FolderProtocol.entries,
                            selected = protocol,
                            label = { it.label() },
                            onSelect = { if (!saving) selectProtocol(it) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = protocol.description(),
                            color = DalbitTheme.colors.textTertiary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    DialogField(
                        value = name,
                        onValueChange = { name = it },
                        label = "이름",
                        placeholder = "예: 거실 NAS",
                        enabled = !saving,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogField(
                            value = host,
                            onValueChange = { host = it },
                            label = "주소",
                            placeholder = "예: 192.168.0.10",
                            enabled = !saving,
                            isError = submitAttempted && hostMissing,
                            supportingText = if (submitAttempted && hostMissing) "주소를 입력하세요" else null,
                            modifier = Modifier.weight(1f),
                        )
                        DialogField(
                            value = port,
                            onValueChange = { port = it },
                            label = "포트",
                            enabled = !saving,
                            keyboardType = KeyboardType.Number,
                            isError = portError,
                            supportingText = if (portError) "1~65535 사이의 포트를 입력하세요" else null,
                            modifier = Modifier.width(120.dp),
                        )
                    }
                    if (protocol == FolderProtocol.SMB) {
                        DialogField(
                            value = share,
                            onValueChange = { share = it },
                            label = "공유 이름",
                            placeholder = "예: video",
                            enabled = !saving,
                            isError = submitAttempted && shareMissing,
                            supportingText = if (submitAttempted && shareMissing) "공유 이름을 입력하세요" else null,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .toggleable(value = secure, enabled = !saving, role = Role.Switch) { selectSecure(it) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "HTTPS",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Switch(
                                checked = secure,
                                onCheckedChange = null,
                                enabled = !saving,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = DalbitTheme.colors.onPrimaryAction,
                                    checkedTrackColor = DalbitTheme.colors.primaryAction,
                                    checkedBorderColor = Color.Transparent,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    uncheckedBorderColor = Color.Transparent,
                                ),
                            )
                        }
                        if (!secure) {
                            Text(
                                text = "비밀번호와 영상이 암호화되지 않고 전송됩니다",
                                color = DalbitTheme.colors.onWarningContainer,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        DialogField(
                            value = path,
                            onValueChange = { path = it },
                            label = "경로 (선택)",
                            enabled = !saving,
                            supportingText = "예: video/anime · 비우면 루트",
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DialogField(
                            value = username,
                            onValueChange = { username = it },
                            label = "사용자 (선택)",
                            enabled = !saving,
                            modifier = Modifier.weight(1f),
                        )
                        DialogField(
                            value = password,
                            onValueChange = { password = it },
                            label = if (initial == null) "비밀번호" else "비밀번호 (비우면 유지)",
                            enabled = !saving,
                            masked = true,
                            passwordVisible = passwordVisible,
                            onTogglePasswordVisibility = { passwordVisible = !passwordVisible },
                            isError = submitAttempted && passwordMissing,
                            supportingText = if (submitAttempted && passwordMissing) "비밀번호를 입력하세요" else null,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (saveError != null) {
                        Text(
                            text = saveError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                Text(
                    text = "PC나 NAS의 공유 폴더(SMB), WebDAV 서버를 추가하면 같은 네트워크에서 바로 " +
                        "재생할 수 있습니다.",
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { close() },
                        enabled = !saving,
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                        Text("취소", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(20.dp))
                    PrimaryPillButton(
                        text = if (saving) "저장 중" else "저장",
                        onClick = {
                            submitAttempted = true
                            if (portValid && !hostMissing && !shareMissing && !passwordMissing) {
                                onSave(
                                    SmbServer(
                                        id = initial?.id ?: UUID.randomUUID().toString(),
                                        name = name,
                                        host = host,
                                        port = portValue ?: 445,
                                        share = if (protocol == FolderProtocol.WEBDAV) {
                                            path.trim().trim('/')
                                        } else {
                                            share
                                        },
                                        username = username,
                                        domain = initial?.domain.orEmpty(),
                                        lastPath = initial?.lastPath.orEmpty(),
                                        protocol = protocol,
                                        secure = secure,
                                        certSha256 = initial?.certSha256.orEmpty(),
                                    ),
                                    if (password.isEmpty()) null else password.toCharArray(),
                                )
                            }
                        },
                        enabled = !saving,
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    enabled: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    masked: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePasswordVisibility: (() -> Unit)? = null,
    isError: Boolean = false,
    supportingText: String? = null,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
        placeholder = placeholder?.let { hint ->
            {
                Text(
                    text = hint,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        },
        singleLine = true,
        enabled = enabled,
        isError = isError,
        supportingText = supportingText?.let { text -> { Text(text, style = MaterialTheme.typography.labelSmall) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = if (masked && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        },
        trailingIcon = onTogglePasswordVisibility?.let { toggle ->
            {
                IconButton(onClick = toggle) {
                    Icon(
                        painter = painterResource(
                            if (passwordVisible) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                        ),
                        contentDescription = if (passwordVisible) "비밀번호 가리기" else "비밀번호 보기",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        colors = dalbitTextFieldColors(),
        shape = RoundedCornerShape(8.dp),
        textStyle = MaterialTheme.typography.bodyLarge,
        modifier = modifier.fillMaxWidth(),
    )
}

/** Filled field: raised container, accent underline on focus, label inside at the top. */
@Composable
private fun dalbitTextFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    errorContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    disabledTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
    errorTextColor = MaterialTheme.colorScheme.onSurface,
    focusedIndicatorColor = MaterialTheme.colorScheme.primary,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
    errorIndicatorColor = MaterialTheme.colorScheme.error,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
    errorLabelColor = MaterialTheme.colorScheme.error,
    focusedSupportingTextColor = DalbitTheme.colors.textTertiary,
    unfocusedSupportingTextColor = DalbitTheme.colors.textTertiary,
    errorSupportingTextColor = MaterialTheme.colorScheme.error,
    focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

/**
 * Certificate decision (trust.html): warning icon and warning-coloured title, the existing two
 * messages, a facts table, then [그래도 신뢰]/[신뢰하고 저장] left and the safe [취소] right.
 */
@Composable
fun TrustCertificateDialog(
    prompt: TrustPrompt,
    saving: Boolean,
    onTrust: () -> Unit,
    onDismiss: () -> Unit,
) {
    val title = if (prompt.pinMismatch) "서버 인증서가 바뀌었습니다" else "인증서를 확인하세요"
    val message = if (prompt.pinMismatch) {
        "이전에 신뢰한 인증서와 다릅니다. 서버 인증서를 직접 바꾸지 않았다면 다른 서버가 " +
            "중간에서 연결을 가로채고 있을 수 있으니 신뢰하지 마세요."
    } else {
        "이 서버의 인증서는 공인 기관이 확인하지 않았습니다. " +
            "지문이 서버 설정 화면의 인증서와 같을 때만 신뢰하세요."
    }

    DalbitDialogScrim(onDismissRequest = { if (!saving) onDismiss() }) {
        Column(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = message,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp),
            )
            GroupedSection(
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp),
                container = MaterialTheme.colorScheme.surfaceContainer,
                shape = RoundedCornerShape(10.dp),
            ) {
                TrustFactRow(label = "발급 대상", value = commonName(prompt.subject))
                GroupDivider()
                TrustFactRow(label = "만료일", value = formatDate(prompt.notAfter))
                GroupDivider()
                TrustFactRow(
                    label = "SHA-256",
                    value = fingerprintLines(prompt.sha256),
                    tabular = true,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onTrust,
                    enabled = !saving,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(
                        text = if (prompt.pinMismatch) "그래도 신뢰" else "신뢰하고 저장",
                        color = if (prompt.pinMismatch) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Spacer(Modifier.width(20.dp))
                PrimaryPillButton("취소", onDismiss, enabled = !saving)
            }
        }
    }
}

@Composable
private fun TrustFactRow(label: String, value: String, tabular: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.width(120.dp),
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = if (tabular) {
                MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum")
            } else {
                MaterialTheme.typography.bodyMedium
            },
            modifier = Modifier.weight(1f),
        )
    }
}

/** "CN=" value of an X.500 subject, or the whole subject when it has none. */
private fun commonName(subject: String): String {
    val cn = subject.split(',').firstOrNull { it.trim().startsWith("CN=", ignoreCase = true) }
    return cn?.substringAfter('=', cn)?.trim()?.trim('"') ?: subject
}

/** "AA:BB:CC:DD EE:FF:..." with four 4-byte groups per line; 32 bytes become two lines. */
private fun fingerprintLines(sha256: String): String {
    val hex = sha256.uppercase(Locale.ROOT).filter { it in '0'..'9' || it in 'A'..'F' }
    val groups = hex.chunked(8).map { group -> group.chunked(2).joinToString(":") }
    return groups.chunked(4).joinToString("\n")
}

/** Delete confirmation (delete-confirm.html); only the saved address and password go away. */
@Composable
fun DeleteFolderDialog(server: SmbServer, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DalbitDialogScrim(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.padding(24.dp).widthIn(max = 400.dp).fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column {
                Text(
                    text = "${server.name}을(를) 삭제할까요?",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp),
                )
                Text(
                    text = "저장된 주소와 비밀번호가 지워집니다. 서버의 파일은 그대로입니다.",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("취소", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(20.dp))
                    DangerPillButton("삭제", onConfirm)
                }
            }
        }
    }
}
