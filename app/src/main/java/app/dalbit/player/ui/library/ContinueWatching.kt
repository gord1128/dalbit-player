package app.dalbit.player.ui.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.R
import app.dalbit.player.data.SmbServer
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.playback.RecentOrder
import app.dalbit.player.playback.RecentSortSpec
import app.dalbit.player.playback.arrangeRecent
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.components.EmptyState
import app.dalbit.player.ui.components.InlineSearchField
import app.dalbit.player.ui.components.LocalLibraryBackdrop
import app.dalbit.player.ui.components.PrimaryPillButton
import app.dalbit.player.ui.components.SecondaryPillButton
import app.dalbit.player.ui.components.SortSegmentedChoice
import app.dalbit.player.ui.components.dalbitFocusRing
import app.dalbit.player.ui.components.liquidGlass
import app.dalbit.player.ui.components.rememberThumbnail
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.PaneTitleStyle
import app.dalbit.player.ui.theme.TimecodeStyle

internal data class ParsedMediaDisplay(val primaryTitle: String, val episodeLabel: String?)

private val PureEpisodePattern = Regex("^(S\\d{1,2}E\\d{1,3}|E\\d{1,3}|EP\\s*\\d{1,3}|\\d{1,3}화|\\d{1,3})$", RegexOption.IGNORE_CASE)
private val TrailingEpisodePattern = Regex("^(.+?)\\s+-\\s+(S\\d{1,2}E\\d{1,3}|E\\d{1,3}|EP\\s*\\d{1,3}|\\d{1,3}화|\\d{1,3})$", RegexOption.IGNORE_CASE)

/**
 * Extracts the human-readable series/movie title for card headings instead of showing raw
 * episode codes like `S01E01` when the folder path already carries the series name.
 */
internal fun parseMediaDisplay(rawName: String, location: String): ParsedMediaDisplay {
    val stripped = displayMediaTitle(rawName).trim()
    TrailingEpisodePattern.matchEntire(stripped)?.let { match ->
        val series = match.groupValues[1].trim()
        val episode = match.groupValues[2].trim()
        if (series.isNotEmpty()) return ParsedMediaDisplay(series, episode)
    }
    if (PureEpisodePattern.matches(stripped) && " · " in location) {
        val pathPart = location.substringAfter(" · ").trim()
        val parts = pathPart.split(" / ").map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isNotEmpty()) {
            val series = parts.first()
            val episode = if (parts.size >= 2) "${parts.drop(1).joinToString(" / ")} · $stripped" else stripped
            return ParsedMediaDisplay(series, episode)
        }
    }
    return ParsedMediaDisplay(stripped.ifEmpty { rawName }, null)
}

internal data class ContinueWatchingPartition(
    val lead: RecentMedia?,
    val activeRest: List<RecentMedia>,
    val completed: List<RecentMedia>,
)

/**
 * Filters [recent] by [query] (matching display title or location) and separates in-progress items
 * from completed items so finished episodes sink below active ones in Recent order.
 */
internal fun partitionContinueWatching(
    recent: List<RecentMedia>,
    query: String,
    locationOf: (RecentMedia) -> String = { it.uri },
): ContinueWatchingPartition {
    val trimmed = query.trim()
    val filtered = if (trimmed.isEmpty()) {
        recent
    } else {
        recent.filter { media ->
            val location = locationOf(media)
            displayMediaTitle(media.name).contains(trimmed, ignoreCase = true) ||
                parseMediaDisplay(media.name, location).primaryTitle.contains(trimmed, ignoreCase = true) ||
                location.contains(trimmed, ignoreCase = true)
        }
    }
    if (filtered.isEmpty()) return ContinueWatchingPartition(null, emptyList(), emptyList())
    val active = filtered.filter { !it.completed }
    val done = filtered.filter { it.completed }
    return if (active.isNotEmpty()) {
        ContinueWatchingPartition(lead = active.first(), activeRest = active.drop(1), completed = done)
    } else {
        ContinueWatchingPartition(lead = done.first(), activeRest = emptyList(), completed = done.drop(1))
    }
}

@Composable
internal fun ContinueWatchingPane(
    recent: List<RecentMedia>,
    servers: List<SmbServer>,
    recentSort: RecentSortSpec = RecentSortSpec(RecentOrder.Recent, RecentOrder.Recent.defaultDirection),
    onSelectRecentSort: (RecentOrder) -> Unit = {},
    onOpenRecent: (RecentMedia) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onOpenDevice: () -> Unit,
    onAddServer: () -> Unit,
    showTitle: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searchFocusRequester = remember { FocusRequester() }
    LaunchedEffect(searchOpen) {
        if (searchOpen) searchFocusRequester.requestFocus()
    }
    if (recent.isEmpty()) {
        BoxWithConstraints(modifier) {
            val horizontal = if (maxWidth >= 600.dp) 40.dp else 24.dp
            Column(Modifier.padding(horizontal = horizontal, vertical = if (showTitle) 28.dp else 12.dp)) {
                if (showTitle) {
                    PaneTitle("이어서 보기")
                    Spacer(Modifier.height(120.dp))
                } else {
                    Spacer(Modifier.height(48.dp))
                }
                EmptyState(
                    title = "아직 본 영상이 없습니다",
                    body = "이 기기나 네트워크 폴더에서 영상을 열면 여기에서 이어 볼 수 있습니다.",
                ) {
                    PrimaryPillButton("이 기기에서 열기", onOpenDevice)
                    SecondaryPillButton("네트워크 폴더 추가", onAddServer)
                }
            }
        }
        return
    }
    val effectiveQuery = if (searchOpen) searchQuery else ""
    val partition = remember(recent, servers, effectiveQuery) {
        partitionContinueWatching(recent, effectiveQuery) { locationLabel(it.uri, servers) }
    }
    val allActive = remember(partition) {
        (listOfNotNull(partition.lead) + partition.activeRest).filter { !it.completed }
    }
    val allCompleted = remember(partition) {
        (listOfNotNull(partition.lead).filter { it.completed }) + partition.completed
    }
    val layout = remember(allActive, allCompleted, recentSort) {
        arrangeRecent(allActive, allCompleted, recentSort, { displayMediaTitle(it.name) })
    }
    val heroMedia = layout.hero
    val compactLead = layout.compactLead
    val activeGridItems = layout.activeGrid
    val completedGridItems = layout.completedGrid
    val listState = rememberLazyListState()
    // Only a change made here jumps to the top; coming back from playback keeps the scroll position.
    var shownSort by remember { mutableStateOf(recentSort) }
    LaunchedEffect(recentSort) {
        if (recentSort != shownSort) {
            shownSort = recentSort
            listState.scrollToItem(0)
        }
    }
    BoxWithConstraints(modifier) {
        val columns = when {
            maxWidth >= 1060.dp -> 4
            maxWidth >= 740.dp -> 3
            maxWidth >= 460.dp -> 2
            else -> 1
        }
        val horizontal = if (maxWidth >= 600.dp) 36.dp else 20.dp
        val fontScale = LocalDensity.current.fontScale
        val stackHeader = maxWidth < 460.dp || fontScale >= 1.25f
        val sortChoiceWidth = if (fontScale >= 1.25f) 184.dp else 148.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = horizontal, end = horizontal, top = if (showTitle) 24.dp else 8.dp, bottom = 32.dp),
        ) {
            item(key = "title") {
                Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                    val headerActions: @Composable () -> Unit = {
                        if (recent.size >= 4) {
                            DalbitIconButton(
                                icon = R.drawable.ic_search,
                                contentDescription = if (searchOpen) "검색 닫기" else "이어서 보기 검색",
                                onClick = {
                                    if (searchOpen) {
                                        searchQuery = ""
                                        searchOpen = false
                                    } else {
                                        searchOpen = true
                                    }
                                },
                                tint = if (searchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        SortSegmentedChoice(
                            options = RecentOrder.entries,
                            selected = recentSort.key,
                            direction = recentSort.direction,
                            label = { it.label },
                            onSelect = onSelectRecentSort,
                            modifier = Modifier.width(sortChoiceWidth),
                        )
                    }
                    if (stackHeader && showTitle) {
                        PaneTitle("이어서 보기")
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) { headerActions() }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (showTitle) PaneTitle("이어서 보기", Modifier.weight(1f))
                            else Spacer(Modifier.weight(1f))
                            headerActions()
                        }
                    }
                    if (searchOpen) {
                        Spacer(Modifier.height(12.dp))
                        InlineSearchField(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            placeholder = "영상 또는 폴더 검색",
                            onClose = {
                                searchQuery = ""
                                searchOpen = false
                            },
                            focusRequester = searchFocusRequester,
                        )
                    }
                }
            }
            if (heroMedia == null && compactLead == null && activeGridItems.isEmpty() && completedGridItems.isEmpty()) {
                item(key = "search-empty") {
                    EmptyState(
                        title = "검색 결과가 없습니다",
                        body = "\"$searchQuery\"와 일치하는 영상이 없습니다.",
                        modifier = Modifier.padding(top = 64.dp),
                    ) {
                        SecondaryPillButton("검색 지우기", onClick = { searchQuery = "" })
                    }
                }
            } else {
                if (heroMedia != null) {
                    item(key = "lead:${heroMedia.key}") {
                        LeadHero(
                            heroMedia,
                            locationLabel(heroMedia.uri, servers),
                            onOpen = { onOpenRecent(heroMedia) },
                            onRemove = { onRemoveRecent(heroMedia.key) },
                        )
                        Spacer(Modifier.height(if (compactLead != null) 14.dp else 24.dp))
                    }
                }
                if (compactLead != null) {
                    item(key = "compact:${compactLead.key}") {
                        CompactResumeStrip(
                            media = compactLead,
                            location = locationLabel(compactLead.uri, servers),
                            onOpen = { onOpenRecent(compactLead) },
                            onRemove = { onRemoveRecent(compactLead.key) },
                        )
                        Spacer(Modifier.height(22.dp))
                    }
                }
                // Keyed by the row's first item: a removal no longer re-keys every row.
                items(activeGridItems.chunked(columns), key = { row -> "a:${row.first().key}" }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        row.forEach { media ->
                            MediaPosterCard(
                                media = media,
                                location = locationLabel(media.uri, servers),
                                onOpen = { onOpenRecent(media) },
                                onRemove = { onRemoveRecent(media.key) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (completedGridItems.isNotEmpty()) {
                    item(key = "completed-header") {
                        Text(
                            text = "다 본 영상",
                            color = DalbitTheme.colors.textTertiary,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
                        )
                    }
                    items(completedGridItems.chunked(columns), key = { row -> "c:${row.first().key}" }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 22.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            row.forEach { media ->
                                MediaPosterCard(
                                    media = media,
                                    location = locationLabel(media.uri, servers),
                                    onOpen = { onOpenRecent(media) },
                                    onRemove = { onRemoveRecent(media.key) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PaneTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        style = PaneTitleStyle,
        modifier = modifier,
    )
}

private fun progressOf(media: RecentMedia): Float? {
    val duration = media.durationSeconds ?: return null
    if (duration <= 0.0) return null
    return if (media.completed) 1f else (media.positionSeconds / duration).toFloat().coerceIn(0f, 1f)
}

@Composable
private fun cardSubtitle(
    media: RecentMedia,
    location: String,
    parsed: ParsedMediaDisplay,
    emphasis: Color,
    rest: Color,
) = buildAnnotatedString {
    val prefix = if (parsed.episodeLabel != null) {
        val source = location.substringBefore(" · ")
        if (source == location) parsed.episodeLabel else "$source · ${parsed.episodeLabel}"
    } else {
        location
    }
    withStyle(SpanStyle(color = rest)) { append(prefix) }
    val duration = media.durationSeconds
    when {
        media.completed -> withStyle(SpanStyle(color = rest)) { append(" · 다 봄") }
        duration != null && duration > 0.0 -> {
            withStyle(SpanStyle(color = rest)) { append(" · ") }
            withStyle(SpanStyle(color = emphasis, fontWeight = FontWeight.Medium)) { append(formatClock(media.positionSeconds)) }
            withStyle(SpanStyle(color = rest)) { append(" / ${formatClock(duration)}") }
        }
    }
}

private val VideoExtensionPattern = Regex("\\.(mkv|mp4|avi|mov|webm|ts|m2ts|flv|wmv|m4v|mpg|mpeg)$", RegexOption.IGNORE_CASE)

/** Strips a trailing video file extension for display while preserving dot-containing or extensionless names. */
fun displayMediaTitle(rawName: String): String {
    val match = VideoExtensionPattern.find(rawName) ?: return rawName
    return if (match.range.first > 0) rawName.substring(0, match.range.first) else rawName
}

/** Full-bleed flat cinema hero rendered only when a real video frame exists. */
@Composable
private fun LeadHero(media: RecentMedia, location: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumbnail by rememberThumbnail(media.thumbnailPath)
    val parsed = remember(media.name, location) { parseMediaDisplay(media.name, location) }
    val shape = RoundedCornerShape(12.dp)
    val action = if (media.completed) "처음부터 재생" else "이어서 재생"
    Box(
        Modifier
            .fillMaxWidth()
            .height(232.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .dalbitFocusRing(shape)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = action,
                onClick = onOpen,
                onLongClick = { menuOpen = true },
                onLongClickLabel = "목록에서 빼기",
            ),
    ) {
        DalbitTheme(darkTheme = true) {
            Box(Modifier.fillMaxSize()) {
                thumbnail?.let {
                    Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.horizontalGradient(
                            0f to Color.Black.copy(alpha = 0.78f),
                            0.5f to Color.Black.copy(alpha = 0.28f),
                            1f to Color.Transparent,
                        ),
                    ),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.2f to Color.Transparent,
                            0.7f to Color.Black.copy(alpha = 0.45f),
                            1f to Color.Black.copy(alpha = 0.85f),
                        ),
                    ),
                )
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 20.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (media.completed) "다시 보기" else "이어서 재생",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(bottom = 3.dp),
                        )
                        Text(
                            parsed.primaryTitle,
                            color = DalbitTheme.colors.onGlassPrimary,
                            style = MaterialTheme.typography.titleLarge.copy(fontSize = 23.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            cardSubtitle(media, location, parsed, DalbitTheme.colors.onGlassPrimary, DalbitTheme.colors.onGlassSecondary),
                            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(top = 3.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PrimaryPillButton(
                        text = action,
                        onClick = onOpen,
                        modifier = Modifier.clearAndSetSemantics { },
                        leadingIcon = R.drawable.ic_play,
                    )
                }
                progressOf(media)?.let { fraction ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.5.dp).background(DalbitTheme.colors.scrubberTrack)) {
                        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp)) {
            val pillShape = RoundedCornerShape(8.dp)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(pillShape)
                    .clickable(role = Role.Button, onClickLabel = "더보기", onClick = { menuOpen = true }),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(pillShape)
                        .background(DalbitTheme.colors.overlayChip),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = "더보기",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                DropdownMenuItem(text = { Text("목록에서 빼기") }, onClick = { menuOpen = false; onRemove() })
            }
        }
    }
}

/** Single-line Liquid Glass resume bar for a thumbnail-less latest episode (replaces empty grey giant heroes). */
@Composable
private fun CompactResumeStrip(media: RecentMedia, location: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val backdrop = LocalLibraryBackdrop.current
    val parsed = remember(media.name, location) { parseMediaDisplay(media.name, location) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .liquidGlass(
                backdrop = backdrop,
                shape = shape,
                tint = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = if (DalbitTheme.colors.isDark) 0.58f else 0.80f),
                blurRadius = 18.dp,
                refractionHeight = 7.dp,
                refractionAmount = 14.dp,
                subtleHighlight = false,
            )
            .dalbitFocusRing(shape)
            .combinedClickable(
                role = Role.Button,
                onClick = onOpen,
                onLongClick = { menuOpen = true },
                onLongClickLabel = "목록에서 빼기",
            )
            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_play),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        ) {
            Text(
                text = "방금 재생",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall,
            )
        }
        Text(
            text = listOfNotNull(parsed.primaryTitle, parsed.episodeLabel).joinToString(" · "),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        media.durationSeconds?.takeIf { it > 0.0 }?.let { dur ->
            Text(
                text = "${formatClock(media.positionSeconds)} / ${formatClock(dur)}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = TimecodeStyle,
                maxLines = 1,
            )
        }
        Box {
            DalbitIconButton(
                icon = R.drawable.ic_more_vert,
                contentDescription = "더보기",
                onClick = { menuOpen = true },
                tint = DalbitTheme.colors.textTertiary,
                iconSize = 18,
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                DropdownMenuItem(text = { Text("목록에서 빼기") }, onClick = { menuOpen = false; onRemove() })
            }
        }
    }
}

/** Frameless 16:9 cinema poster card with flat edge, time badge, ivory progress bar, and parsed series title. */
@Composable
private fun MediaPosterCard(
    media: RecentMedia,
    location: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumbnail by rememberThumbnail(media.thumbnailPath, with(LocalDensity.current) { 360.dp.roundToPx() })
    val parsed = remember(media.name, location) { parseMediaDisplay(media.name, location) }
    val cardShape = RoundedCornerShape(9.dp)
    val chipShape = RoundedCornerShape(7.dp)
    Column(
        modifier = modifier
            .clip(cardShape)
            .dalbitFocusRing(cardShape)
            .combinedClickable(
                role = Role.Button,
                onClick = onOpen,
                onLongClick = { menuOpen = true },
                onLongClickLabel = "목록에서 빼기",
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            thumbnail?.let {
                Image(
                    bitmap = it,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .alpha(if (media.completed) 0.78f else 1f),
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.65f),
                        ),
                    ),
                )
            } ?: Icon(
                painterResource(R.drawable.ic_movie),
                contentDescription = null,
                tint = DalbitTheme.colors.textTertiary.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.Center).size(22.dp),
            )

            Box(Modifier.align(Alignment.TopEnd)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(chipShape)
                        .clickable(role = Role.Button, onClickLabel = "더보기", onClick = { menuOpen = true }),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(chipShape)
                            .background(DalbitTheme.colors.overlayChip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_vert),
                            contentDescription = "더보기",
                            tint = DalbitTheme.colors.onGlassSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    DropdownMenuItem(text = { Text("목록에서 빼기") }, onClick = { menuOpen = false; onRemove() })
                }
            }

            if (thumbnail != null && !media.completed && media.positionSeconds > 0.0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 8.dp, bottom = 9.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(DalbitTheme.colors.overlayBadge)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = formatClock(media.positionSeconds),
                        color = DalbitTheme.colors.onGlassPrimary,
                        style = TimecodeStyle,
                    )
                }
            }

            progressOf(media)?.let { fraction ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(if (thumbnail != null) DalbitTheme.colors.scrubberTrack else MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .fillMaxHeight()
                            .background(if (thumbnail != null) DalbitTheme.colors.videoProgressActive else MaterialTheme.colorScheme.primary),
                    )
                }
            }
        }

        Text(
            text = parsed.primaryTitle,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp),
        )
        Text(
            text = cardSubtitle(media, location, parsed, MaterialTheme.colorScheme.onSurface, DalbitTheme.colors.textTertiary),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}
