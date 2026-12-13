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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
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
import app.dalbit.player.ui.components.EmptyState
import app.dalbit.player.ui.components.ListDivider
import app.dalbit.player.ui.components.PrimaryPillButton
import app.dalbit.player.ui.components.SecondaryPillButton
import app.dalbit.player.ui.components.SegmentedChoice
import app.dalbit.player.ui.components.rememberThumbnail
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.PaneTitleStyle

private enum class RecentOrder(val label: String) { Recent("최근"), Name("이름") }

/** Two columns of rows only when each column still fits a thumbnail and a readable name. */
private val TwoColumnMinWidth = 900.dp

@Composable
internal fun ContinueWatchingPane(
    recent: List<RecentMedia>,
    servers: List<SmbServer>,
    onOpenRecent: (RecentMedia) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onOpenDevice: () -> Unit,
    onAddServer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var order by rememberSaveable { mutableStateOf(RecentOrder.Recent) }
    if (recent.isEmpty()) {
        BoxWithConstraints(modifier) {
            val horizontal = if (maxWidth >= 600.dp) 40.dp else 24.dp
            Column(Modifier.padding(horizontal = horizontal, vertical = 28.dp)) {
                PaneTitle("이어서 보기")
                Spacer(Modifier.height(120.dp))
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
    // The newest item always leads; the order switch sorts the rest.
    val lead = recent.first()
    val rest = recent.drop(1).let { items ->
        if (order == RecentOrder.Name) items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }) else items
    }
    BoxWithConstraints(modifier) {
        val columns = if (maxWidth >= TwoColumnMinWidth) 2 else 1
        val horizontal = if (maxWidth >= 600.dp) 40.dp else 24.dp
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = horizontal, end = horizontal, top = 28.dp, bottom = 32.dp),
        ) {
            item(key = "title") {
                Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaneTitle("이어서 보기", Modifier.weight(1f))
                    SegmentedChoice(
                        options = RecentOrder.entries,
                        selected = order,
                        label = { it.label },
                        onSelect = { order = it },
                        modifier = Modifier.width(140.dp),
                    )
                }
            }
            item(key = "lead:${lead.key}") {
                LeadStrip(
                    lead,
                    locationLabel(lead.uri, servers),
                    onOpen = { onOpenRecent(lead) },
                    onRemove = { onRemoveRecent(lead.key) },
                )
                Spacer(Modifier.height(16.dp))
            }
            // Keyed by the row's first item: a removal no longer re-keys every row.
            items(rest.chunked(columns), key = { row -> row.first().key }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    row.forEach { media ->
                        RecentRow(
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
private fun timeLine(media: RecentMedia, location: String, emphasis: Color, rest: Color) = buildAnnotatedString {
    withStyle(SpanStyle(color = rest)) { append(location) }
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

/** The newest video: its last frame large, title and time over a scrim, one primary action. */
@Composable
private fun LeadStrip(media: RecentMedia, location: String, onOpen: () -> Unit, onRemove: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumbnail by rememberThumbnail(media.thumbnailPath)
    val shape = RoundedCornerShape(12.dp)
    val action = if (media.completed) "처음부터 재생" else "이어서 재생"
    Box(
        Modifier
            .fillMaxWidth()
            .height(312.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = action,
                onClick = onOpen,
                onLongClick = { menuOpen = true },
                onLongClickLabel = "목록에서 빼기",
            ),
    ) {
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            DropdownMenuItem(text = { Text("목록에서 빼기") }, onClick = { menuOpen = false; onRemove() })
        }
        thumbnail?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.3f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))
            )
        )
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 28.dp, end = 24.dp, bottom = 24.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    media.name,
                    color = DalbitTheme.colors.onGlassPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    timeLine(media, location, DalbitTheme.colors.onGlassPrimary, DalbitTheme.colors.onGlassSecondary),
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.padding(top = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // The whole strip is the button for TalkBack; this pill is its visible affordance.
            PrimaryPillButton(
                text = action,
                onClick = onOpen,
                modifier = Modifier.clearAndSetSemantics { },
                leadingIcon = R.drawable.ic_play,
            )
        }
        progressOf(media)?.let { fraction ->
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(DalbitTheme.colors.scrubberTrack)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(DalbitTheme.colors.onGlassPrimary))
            }
        }
    }
}

@Composable
private fun RecentRow(
    media: RecentMedia,
    location: String,
    onOpen: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val thumbnail by rememberThumbnail(media.thumbnailPath, with(LocalDensity.current) { 128.dp.roundToPx() })
    Column(modifier) {
        Box {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = onOpen,
                        onLongClick = { menuOpen = true },
                        onLongClickLabel = "목록에서 빼기",
                    )
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    Modifier.size(width = 128.dp, height = 72.dp).clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    thumbnail?.let {
                        Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    progressOf(media)?.let { fraction ->
                        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.55f))) {
                            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(DalbitTheme.colors.onGlassPrimary))
                        }
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        media.name,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        timeLine(media, location, MaterialTheme.colorScheme.onSurface, DalbitTheme.colors.textTertiary),
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        modifier = Modifier.padding(top = 4.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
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
        ListDivider()
    }
}
