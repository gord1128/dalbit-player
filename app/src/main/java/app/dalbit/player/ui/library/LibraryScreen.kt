package app.dalbit.player.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.data.FolderPin
import app.dalbit.player.data.SmbServer
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.update.UpdateState
import kotlinx.coroutines.launch

/** Where the library's content area points; the drawer is the only navigation. */
sealed interface LibraryDestination {
    data object ContinueWatching : LibraryDestination
    data class Folder(val serverId: String) : LibraryDestination
    data object Settings : LibraryDestination
}

/** Below this width the drawer folds behind a menu button (portrait, split screen). */
private val PermanentDrawerMinWidth = 600.dp
private val DrawerWidth = 288.dp

/**
 * Library shell: navigation drawer (이어서 보기 · 위치 · 설정) beside the selected content. The
 * folder content is supplied by the caller so the network browser stays in NasScreen.
 */
@Composable
fun LibraryScreen(
    destination: LibraryDestination,
    onNavigate: (LibraryDestination) -> Unit,
    recent: List<RecentMedia>,
    onOpenRecent: (RecentMedia) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onOpenDevice: () -> Unit,
    servers: List<SmbServer>,
    onAddServer: () -> Unit,
    onEditServer: (SmbServer) -> Unit,
    onRemoveServer: (SmbServer) -> Unit,
    serverLabel: (SmbServer) -> String,
    pins: List<FolderPin>,
    onOpenPin: (FolderPin) -> Unit,
    onRemovePin: (FolderPin) -> Unit,
    folderContent: @Composable (Modifier) -> Unit,
    thumbnailCacheBytes: Long,
    onClearThumbnails: () -> Unit,
    onOpenLicenses: () -> Unit,
    updateState: UpdateState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenInstallPermission: () -> Unit,
    onCancelUpdateInstall: () -> Unit,
    settings: PlayerSettingsState,
    modifier: Modifier = Modifier,
) {
    val content: @Composable (Modifier) -> Unit = { contentModifier ->
        when (destination) {
            LibraryDestination.ContinueWatching -> ContinueWatchingPane(
                recent = recent,
                servers = servers,
                onOpenRecent = onOpenRecent,
                onRemoveRecent = onRemoveRecent,
                onOpenDevice = onOpenDevice,
                onAddServer = onAddServer,
                modifier = contentModifier,
            )
            is LibraryDestination.Folder -> folderContent(contentModifier)
            LibraryDestination.Settings -> SettingsPane(
                settings = settings,
                thumbnailCacheBytes = thumbnailCacheBytes,
                onClearThumbnails = onClearThumbnails,
                onOpenLicenses = onOpenLicenses,
                updateState = updateState,
                onCheckUpdate = onCheckUpdate,
                onDownloadUpdate = onDownloadUpdate,
                onInstallUpdate = onInstallUpdate,
                onOpenInstallPermission = onOpenInstallPermission,
                onCancelUpdateInstall = onCancelUpdateInstall,
                modifier = contentModifier,
            )
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (maxWidth >= PermanentDrawerMinWidth) {
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier
                        .width(DrawerWidth)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    LibraryDrawer(
                        destination = destination,
                        recentCount = recent.size,
                        servers = servers,
                        serverLabel = serverLabel,
                        onNavigate = onNavigate,
                        onOpenDevice = onOpenDevice,
                        onAddServer = onAddServer,
                        onEditServer = onEditServer,
                        onRemoveServer = onRemoveServer,
                        pins = pins,
                        onOpenPin = onOpenPin,
                        onRemovePin = onRemovePin,
                        modifier = Modifier.safeDrawingPadding(),
                    )
                }
                VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                content(Modifier.weight(1f).fillMaxHeight().safeDrawingPadding())
            }
        } else {
            val drawerState = rememberDrawerState(DrawerValue.Closed)
            val scope = rememberCoroutineScope()
            fun closeThen(action: () -> Unit) {
                scope.launch { drawerState.close() }
                action()
            }
            BackHandler(enabled = drawerState.isOpen) { scope.launch { drawerState.close() } }
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.width(DrawerWidth),
                    ) {
                        LibraryDrawer(
                            destination = destination,
                            recentCount = recent.size,
                            servers = servers,
                            serverLabel = serverLabel,
                            onNavigate = { closeThen { onNavigate(it) } },
                            onOpenDevice = { closeThen(onOpenDevice) },
                            onAddServer = { closeThen(onAddServer) },
                            onEditServer = { closeThen { onEditServer(it) } },
                            onRemoveServer = { closeThen { onRemoveServer(it) } },
                            pins = pins,
                            onOpenPin = { closeThen { onOpenPin(it) } },
                            onRemovePin = { closeThen { onRemovePin(it) } },
                        )
                    }
                },
            ) {
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DalbitIconButton(
                            icon = R.drawable.ic_menu,
                            contentDescription = "메뉴 열기",
                            onClick = { scope.launch { drawerState.open() } },
                        )
                    }
                    content(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun LibraryDrawer(
    destination: LibraryDestination,
    recentCount: Int,
    servers: List<SmbServer>,
    serverLabel: (SmbServer) -> String,
    onNavigate: (LibraryDestination) -> Unit,
    onOpenDevice: () -> Unit,
    onAddServer: () -> Unit,
    onEditServer: (SmbServer) -> Unit,
    onRemoveServer: (SmbServer) -> Unit,
    pins: List<FolderPin>,
    onOpenPin: (FolderPin) -> Unit,
    onRemovePin: (FolderPin) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp)) {
        Text(
            "달빛",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 16.dp),
        )
        // Folders can outnumber the screen height (or a large font): the list scrolls, settings stays put.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            DrawerRow(
                icon = R.drawable.ic_schedule,
                label = "이어서 보기",
                selected = destination == LibraryDestination.ContinueWatching,
                badge = recentCount.takeIf { it > 0 }?.toString(),
                onClick = { onNavigate(LibraryDestination.ContinueWatching) },
            )
            Text(
                "위치",
                color = DalbitTheme.colors.textTertiary,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
            )
            DrawerRow(icon = R.drawable.ic_smartphone, label = "이 기기", selected = false, onClick = onOpenDevice)
            servers.forEach { server ->
                var menuOpen by remember(server.id) { mutableStateOf(false) }
                Box {
                    DrawerRow(
                        icon = R.drawable.ic_folder,
                        label = server.name,
                        supporting = serverLabel(server),
                        selected = destination == LibraryDestination.Folder(server.id),
                        onClick = { onNavigate(LibraryDestination.Folder(server.id)) },
                        onLongClick = { menuOpen = true },
                        onLongClickLabel = "편집 또는 삭제",
                    )
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        DropdownMenuItem(
                            text = { Text("편집") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_edit), null, Modifier.size(20.dp)) },
                            onClick = { menuOpen = false; onEditServer(server) },
                        )
                        DropdownMenuItem(
                            text = { Text("삭제", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(painterResource(R.drawable.ic_delete), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
                            },
                            onClick = { menuOpen = false; onRemoveServer(server) },
                        )
                    }
                }
            }
            val pinned = pins.filter { pin -> servers.any { it.id == pin.serverId } }
            if (pinned.isNotEmpty()) {
                Text(
                    "고정한 폴더",
                    color = DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                )
                pinned.forEach { pin ->
                    val server = servers.firstOrNull { it.id == pin.serverId } ?: return@forEach
                    var menuOpen by remember(pin) { mutableStateOf(false) }
                    Box {
                        DrawerRow(
                            icon = R.drawable.ic_pin,
                            label = pinLabel(pin, server.name),
                            supporting = server.name,
                            selected = false,
                            onClick = { onOpenPin(pin) },
                            onLongClick = { menuOpen = true },
                            onLongClickLabel = "고정 해제",
                        )
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            DropdownMenuItem(
                                text = { Text("고정 해제") },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_pin), null, Modifier.size(20.dp)) },
                                onClick = { menuOpen = false; onRemovePin(pin) },
                            )
                        }
                    }
                }
            }
            DrawerRow(
                icon = R.drawable.ic_add,
                label = "네트워크 폴더 추가",
                selected = false,
                muted = true,
                onClick = onAddServer,
            )
        }
        DrawerRow(
            icon = R.drawable.ic_settings,
            label = "설정",
            selected = destination == LibraryDestination.Settings,
            onClick = { onNavigate(LibraryDestination.Settings) },
        )
    }
}

/** Material 3 drawer item (56dp, pill indicator) with long press, which NavigationDrawerItem lacks. */
@Composable
private fun DrawerRow(
    @DrawableRes icon: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    supporting: String? = null,
    badge: String? = null,
    muted: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val content = when {
        selected -> colors.onPrimaryContainer
        else -> colors.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .combinedClickable(
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
            )
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                label,
                color = content,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (muted) FontWeight.Normal else FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (supporting != null) {
                Text(
                    supporting,
                    color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.75f) else DalbitTheme.colors.textTertiary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (badge != null) {
            Text(badge, color = content, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
        }
    }
}

/** The sidebar label of a pinned folder: its last path segment, or the server name for the share root. */
internal fun pinLabel(pin: FolderPin, serverName: String): String =
    pin.path.split('/').lastOrNull { it.isNotEmpty() } ?: serverName

/** "거실 NAS" for a network URI whose host matches a saved folder, "이 기기" for local files. */
internal fun locationLabel(uri: String, servers: List<SmbServer>): String {
    val parsed = Uri.parse(uri)
    return when (parsed.scheme) {
        "smb", "dav", "davs" -> {
            val host = parsed.host.orEmpty()
            servers.firstOrNull { it.host.removePrefix("[").removeSuffix("]").equals(host, ignoreCase = true) }?.name ?: host
        }
        else -> "이 기기"
    }
}

/** h:mm:ss for an hour or more, otherwise mm:ss. */
internal fun formatClock(seconds: Double): String {
    val total = seconds.coerceAtLeast(0.0).toLong()
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
