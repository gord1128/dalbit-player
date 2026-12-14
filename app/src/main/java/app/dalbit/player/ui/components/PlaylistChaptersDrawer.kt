package app.dalbit.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.playback.Episode
import app.dalbit.player.playback.EpisodePlaylist
import app.dalbit.player.playback.MediaChapter
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.ui.library.displayMediaTitle
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.LocalReduceMotion
import app.dalbit.player.ui.theme.TimecodeStyle

private enum class PlaylistDrawerTab(val label: String) {
    Episodes("회차"),
    Chapters("챕터"),
}

/**
 * IINA-inspired in-player drawer for jumping between episodes in the folder and container
 * chapters without leaving video playback.
 */
@Composable
fun PlaylistChaptersDrawer(
    isOpen: Boolean,
    onClose: () -> Unit,
    playlist: EpisodePlaylist,
    chapters: List<MediaChapter>,
    positionSeconds: Double,
    recent: List<RecentMedia>,
    onSelectEpisode: (Episode) -> Unit,
    onSeekTo: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasEpisodes = playlist.items.size > 1
    val hasChapters = chapters.isNotEmpty()
    val availableTabs = remember(hasEpisodes, hasChapters) {
        buildList {
            if (hasEpisodes) add(PlaylistDrawerTab.Episodes)
            if (hasChapters) add(PlaylistDrawerTab.Chapters)
        }
    }
    var selectedTab by remember(hasEpisodes, hasChapters) {
        mutableStateOf(if (hasEpisodes) PlaylistDrawerTab.Episodes else PlaylistDrawerTab.Chapters)
    }
    val activeTab = if (selectedTab in availableTabs) selectedTab else availableTabs.firstOrNull()

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val bottomSheetMode = maxWidth < 600.dp
        val reduceMotion = LocalReduceMotion.current
        val dismissDragPx = with(LocalDensity.current) { 72.dp.toPx() }
        AnimatedVisibility(
            visible = isOpen && activeTab != null,
            enter = when {
                reduceMotion -> EnterTransition.None
                bottomSheetMode -> slideInVertically(initialOffsetY = { it })
                else -> slideInHorizontally(initialOffsetX = { it })
            },
            exit = when {
                reduceMotion -> ExitTransition.None
                bottomSheetMode -> slideOutVertically(targetOffsetY = { it })
                else -> slideOutHorizontally(targetOffsetX = { it })
            },
            modifier = Modifier.align(if (bottomSheetMode) Alignment.BottomCenter else Alignment.CenterEnd),
        ) {
            val sheetShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            val panelBody: @Composable (Modifier) -> Unit = { colModifier ->
                var sheetDragY by remember(isOpen) { mutableFloatStateOf(0f) }
                Column(modifier = colModifier) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (bottomSheetMode) {
                                    Modifier.pointerInput(isOpen, dismissDragPx) {
                                        detectVerticalDragGestures(
                                            onDragStart = { sheetDragY = 0f },
                                            onDragEnd = {
                                                if (sheetDragY >= dismissDragPx) onClose()
                                                sheetDragY = 0f
                                            },
                                            onDragCancel = { sheetDragY = 0f },
                                        ) { _, dragAmount ->
                                            if (dragAmount > 0f) sheetDragY += dragAmount
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                    ) {
                        if (bottomSheetMode) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .padding(top = 10.dp, bottom = 2.dp)
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(MaterialTheme.colorScheme.outlineVariant),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 8.dp, top = if (bottomSheetMode) 6.dp else 12.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when (activeTab) {
                                    PlaylistDrawerTab.Episodes -> "회차 목록 · ${playlist.items.size}화"
                                    PlaylistDrawerTab.Chapters -> "챕터"
                                    null -> "목록"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            DalbitIconButton(
                                icon = R.drawable.ic_close,
                                contentDescription = "목록 닫기",
                                onClick = onClose,
                                tint = MaterialTheme.colorScheme.secondary,
                                iconSize = 20,
                            )
                        }
                    }

                    if (availableTabs.size > 1 && activeTab != null) {
                        SegmentedChoice(
                            options = availableTabs,
                            selected = activeTab,
                            label = { it.label },
                            onSelect = { selectedTab = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (activeTab) {
                            PlaylistDrawerTab.Episodes -> EpisodeListContent(
                                playlist = playlist,
                                recent = recent,
                                onSelectEpisode = { episode ->
                                    onSelectEpisode(episode)
                                    onClose()
                                },
                            )
                            PlaylistDrawerTab.Chapters -> ChapterListContent(
                                chapters = chapters,
                                positionSeconds = positionSeconds,
                                onSeekTo = { start ->
                                    onSeekTo(start)
                                    onClose()
                                },
                            )
                            null -> Unit
                        }
                    }
                }
            }

            if (bottomSheetMode) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.68f)
                        .clip(sheetShape)
                        .background(DalbitTheme.colors.glassDrawer)
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                    panelBody(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                            ),
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .width(InspectorDrawerWidth)
                        .fillMaxHeight()
                        .background(DalbitTheme.colors.glassDrawer)
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                    panelBody(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeListContent(
    playlist: EpisodePlaylist,
    recent: List<RecentMedia>,
    onSelectEpisode: (Episode) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(playlist.currentIndex) {
        if (playlist.currentIndex > 0 && playlist.currentIndex < playlist.items.size) {
            listState.scrollToItem((playlist.currentIndex - 1).coerceAtLeast(0))
        }
    }
    val recentByUri = remember(recent) { recent.associateBy { it.uri } }
    val recentByName = remember(recent) { recent.associateBy { it.name } }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(playlist.items, key = { index, ep -> "${ep.uri}:$index" }) { index, episode ->
            val current = index == playlist.currentIndex
            val entry = recentByUri[episode.uri.toString()] ?: recentByName[episode.name]
            val statusText = when {
                current -> "재생 중"
                entry == null -> null
                entry.completed -> "다 봄"
                entry.positionSeconds >= 1.0 -> "${ControlCapsule.formatTime(entry.positionSeconds)}까지"
                else -> null
            }
            DrawerListRow(
                leading = "${index + 1}",
                title = displayMediaTitle(episode.name),
                status = statusText,
                selected = current,
                onClick = { if (!current) onSelectEpisode(episode) },
            )
        }
    }
}

@Composable
private fun ChapterListContent(
    chapters: List<MediaChapter>,
    positionSeconds: Double,
    onSeekTo: (Double) -> Unit,
) {
    val activeIndex = remember(chapters, positionSeconds) {
        chapters.indexOfLast { it.startSeconds <= positionSeconds + 0.05 }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(activeIndex) {
        if (activeIndex > 0 && activeIndex < chapters.size) {
            listState.scrollToItem((activeIndex - 1).coerceAtLeast(0))
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(chapters, key = { index, chapter -> "${chapter.startSeconds}:$index" }) { index, chapter ->
            val current = index == activeIndex
            val title = chapter.title.trim().ifEmpty { "챕터 ${index + 1}" }
            DrawerListRow(
                leading = ControlCapsule.formatTime(chapter.startSeconds),
                title = title,
                status = if (current) "현재" else null,
                selected = current,
                onClick = { onSeekTo(chapter.startSeconds) },
                leadingWide = true,
            )
        }
    }
}

@Composable
private fun DrawerListRow(
    leading: String,
    title: String,
    status: String?,
    selected: Boolean,
    onClick: () -> Unit,
    leadingWide: Boolean = false,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        DalbitTheme.colors.glassDrawer
    }
    val titleColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val secondaryColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
    } else {
        DalbitTheme.colors.textTertiary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(MaterialTheme.shapes.small)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = leading,
            color = secondaryColor,
            style = TimecodeStyle,
            modifier = Modifier.widthIn(min = if (leadingWide) 46.dp else 24.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = title,
            color = titleColor,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (status != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = status,
                color = secondaryColor,
                style = TimecodeStyle,
                maxLines = 1,
            )
        }
    }
}
