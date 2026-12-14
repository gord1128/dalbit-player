package app.dalbit.player.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.data.FolderPin
import app.dalbit.player.data.FolderProtocol
import app.dalbit.player.data.SmbServer
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.playback.RecentOrder
import app.dalbit.player.playback.RecentSortSpec
import app.dalbit.player.ui.components.DalbitIconButton
import app.dalbit.player.ui.components.LocalLibraryBackdrop
import app.dalbit.player.ui.components.dalbitFocusRing
import app.dalbit.player.ui.components.liquidGlass
import app.dalbit.player.ui.components.rememberThumbnail
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.LocalReduceMotion
import app.dalbit.player.update.UpdateState
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import kotlinx.coroutines.launch

/** Where the library's content area points; the drawer is the only navigation. */
sealed interface LibraryDestination {
    data object ContinueWatching : LibraryDestination
    data class Folder(val serverId: String) : LibraryDestination
    data object Settings : LibraryDestination
}

/** M3 Expanded breakpoint: below 840 dp the drawer folds behind a menu button (portrait, split screen). */
private val PermanentDrawerMinWidth = 840.dp
private val DrawerWidth = 216.dp
private val CollapsedDrawerWidth = 60.dp

/**
 * Library shell: navigation drawer (이어서 보기 · 위치 · 설정) beside the selected content. The
 * folder content is supplied by the caller so the network browser stays in NasScreen.
 */
@Composable
fun LibraryScreen(
    destination: LibraryDestination,
    onNavigate: (LibraryDestination) -> Unit,
    recent: List<RecentMedia>,
    recentSort: RecentSortSpec = RecentSortSpec(RecentOrder.Recent, RecentOrder.Recent.defaultDirection),
    onSelectRecentSort: (RecentOrder) -> Unit = {},
    onOpenRecent: (RecentMedia) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onHideRecent: (String) -> Unit = onRemoveRecent,
    onRestoreRecent: (String) -> Unit = {},
    onOpenDevice: () -> Unit,
    servers: List<SmbServer>,
    onAddServer: () -> Unit,
    onEditServer: (SmbServer) -> Unit,
    onRemoveServer: (SmbServer) -> Unit,
    serverLabel: (SmbServer) -> String,
    pins: List<FolderPin>,
    /** Path inside the open server folder, so the pinned row can show the current location. */
    currentFolderPath: String? = null,
    onOpenPin: (FolderPin) -> Unit,
    onRemovePin: (FolderPin) -> Unit,
    onRestorePin: (FolderPin) -> Unit = {},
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
    sidebarCollapsed: Boolean = false,
    onToggleSidebarCollapsed: () -> Unit = {},
) {
    val reduceMotion = LocalReduceMotion.current
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val removeRecentWithUndo: (String) -> Unit = { key ->
        onHideRecent(key)
        snackbarScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "목록에서 뺐습니다",
                actionLabel = "실행 취소",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onRestoreRecent(key)
            } else {
                onRemoveRecent(key)
            }
        }
    }
    val removePinWithUndo: (FolderPin) -> Unit = { pin ->
        onRemovePin(pin)
        snackbarScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "고정을 해제했습니다",
                actionLabel = "실행 취소",
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                onRestorePin(pin)
            }
        }
    }
    val showMessage: (String) -> Unit = { msg ->
        snackbarScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = msg, duration = SnackbarDuration.Short)
        }
    }
    val content: @Composable (Modifier, Boolean) -> Unit = { contentModifier, showPaneTitle ->
        AnimatedContent(
            targetState = destination,
            transitionSpec = {
                if (reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                }
            },
            label = "libraryDestination",
            modifier = contentModifier,
        ) { currentDestination ->
            when (currentDestination) {
                LibraryDestination.ContinueWatching -> ContinueWatchingPane(
                    recent = recent,
                    servers = servers,
                    recentSort = recentSort,
                    onSelectRecentSort = onSelectRecentSort,
                    onOpenRecent = onOpenRecent,
                    onRemoveRecent = removeRecentWithUndo,
                    onOpenDevice = onOpenDevice,
                    onAddServer = onAddServer,
                    showTitle = showPaneTitle,
                    modifier = Modifier.fillMaxSize(),
                )
                is LibraryDestination.Folder -> folderContent(Modifier.fillMaxSize())
                LibraryDestination.Settings -> SettingsPane(
                    settings = settings,
                    thumbnailCacheBytes = thumbnailCacheBytes,
                    onClearThumbnails = {
                        onClearThumbnails()
                        showMessage("썸네일 캐시를 비웠습니다")
                    },
                    onOpenLicenses = onOpenLicenses,
                    updateState = updateState,
                    onCheckUpdate = onCheckUpdate,
                    onDownloadUpdate = onDownloadUpdate,
                    onInstallUpdate = onInstallUpdate,
                    onOpenInstallPermission = onOpenInstallPermission,
                    onCancelUpdateInstall = onCancelUpdateInstall,
                    showTitle = showPaneTitle,
                    onShowMessage = showMessage,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val libraryBackdrop = rememberLayerBackdrop()
        val ambientThumbnailPath = remember(recent) {
            recent.firstOrNull { !it.completed && !it.thumbnailPath.isNullOrBlank() }?.thumbnailPath
                ?: recent.firstOrNull { !it.thumbnailPath.isNullOrBlank() }?.thumbnailPath
        }
        // The blurred artwork is the Continue Watching signature; folder and settings stay clean.
        val ambientBitmap by rememberThumbnail(
            ambientThumbnailPath.takeIf { destination == LibraryDestination.ContinueWatching },
        )
        val bgColor = MaterialTheme.colorScheme.background
        val isDark = DalbitTheme.colors.isDark

        Box(Modifier.fillMaxSize().layerBackdrop(libraryBackdrop)) {
            Box(Modifier.fillMaxSize().background(bgColor))
            if (destination == LibraryDestination.ContinueWatching) {
                ambientBitmap?.let { bitmap ->
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = remember { ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.55f) }) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.62f)
                            .blur(64.dp)
                            .alpha(if (isDark) 0.24f else 0.18f),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.65f)
                            .background(
                                Brush.verticalGradient(
                                    0f to bgColor.copy(alpha = if (isDark) 0.42f else 0.48f),
                                    0.55f to bgColor.copy(alpha = if (isDark) 0.84f else 0.88f),
                                    1f to bgColor,
                                ),
                            ),
                    )
                }
            }
        }

        CompositionLocalProvider(LocalLibraryBackdrop provides libraryBackdrop) {
            if (maxWidth >= PermanentDrawerMinWidth) {
                val animatedWidth by animateDpAsState(
                    targetValue = if (sidebarCollapsed) CollapsedDrawerWidth else DrawerWidth,
                    animationSpec = if (reduceMotion) snap() else tween(200),
                    label = "sidebarWidth",
                )
                val sidebarShape = RoundedCornerShape(topEnd = 14.dp, bottomEnd = 14.dp)
                Box(Modifier.fillMaxSize()) {
                    content(Modifier.fillMaxSize().padding(start = animatedWidth).safeDrawingPadding(), true)
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .width(animatedWidth)
                            .fillMaxHeight()
                            .liquidGlass(
                                backdrop = libraryBackdrop,
                                shape = sidebarShape,
                                tint = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (isDark) 0.68f else 0.74f),
                                blurRadius = 28.dp,
                                refractionHeight = 10.dp,
                                refractionAmount = 20.dp,
                                subtleHighlight = isDark,
                            )
                            .clipToBounds()
                    ) {
                        if (sidebarCollapsed) {
                            LibraryRail(
                                destination = destination,
                                servers = servers,
                                pins = pins,
                                currentFolderPath = currentFolderPath,
                                onNavigate = onNavigate,
                                onOpenDevice = onOpenDevice,
                                onAddServer = onAddServer,
                                onEditServer = onEditServer,
                                onRemoveServer = onRemoveServer,
                                onOpenPin = onOpenPin,
                                onRemovePin = removePinWithUndo,
                                onExpand = onToggleSidebarCollapsed,
                                modifier = Modifier.safeDrawingPadding(),
                            )
                        } else {
                            LibraryDrawer(
                                destination = destination,
                                recentCount = recent.size,
                                servers = servers,
                                serverLabel = serverLabel,
                                currentFolderPath = currentFolderPath,
                                onNavigate = onNavigate,
                                onOpenDevice = onOpenDevice,
                                onAddServer = onAddServer,
                                onEditServer = onEditServer,
                                onRemoveServer = onRemoveServer,
                                pins = pins,
                                onOpenPin = onOpenPin,
                                onRemovePin = removePinWithUndo,
                                onCollapse = onToggleSidebarCollapsed,
                                modifier = Modifier.requiredWidth(DrawerWidth).safeDrawingPadding(),
                            )
                        }
                        VerticalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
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
                                currentFolderPath = currentFolderPath,
                                onNavigate = { closeThen { onNavigate(it) } },
                                onOpenDevice = { closeThen(onOpenDevice) },
                                onAddServer = { closeThen(onAddServer) },
                                onEditServer = { closeThen { onEditServer(it) } },
                                onRemoveServer = { closeThen { onRemoveServer(it) } },
                                pins = pins,
                                onOpenPin = { closeThen { onOpenPin(it) } },
                                onRemovePin = { closeThen { removePinWithUndo(it) } },
                            )
                        }
                    },
                ) {
                    val topTitle = when (destination) {
                        LibraryDestination.ContinueWatching -> "이어서 보기"
                        is LibraryDestination.Folder -> servers.firstOrNull { it.id == destination.serverId }?.name ?: "네트워크 폴더"
                        LibraryDestination.Settings -> "설정"
                    }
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
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = topTitle,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        content(Modifier.weight(1f).fillMaxWidth(), false)
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(16.dp),
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                actionColor = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun LibraryDrawer(
    destination: LibraryDestination,
    recentCount: Int,
    servers: List<SmbServer>,
    serverLabel: (SmbServer) -> String,
    currentFolderPath: String?,
    onNavigate: (LibraryDestination) -> Unit,
    onOpenDevice: () -> Unit,
    onAddServer: () -> Unit,
    onEditServer: (SmbServer) -> Unit,
    onRemoveServer: (SmbServer) -> Unit,
    pins: List<FolderPin>,
    onOpenPin: (FolderPin) -> Unit,
    onRemovePin: (FolderPin) -> Unit,
    modifier: Modifier = Modifier,
    onCollapse: (() -> Unit)? = null,
) {
    val openServerId = (destination as? LibraryDestination.Folder)?.serverId
    Column(modifier.fillMaxHeight().padding(horizontal = 12.dp, vertical = 16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = if (onCollapse != null) 0.dp else 16.dp, top = 4.dp, bottom = 16.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.ic_brand_mark),
                contentDescription = null,
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "달빛",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (onCollapse != null) {
                DalbitIconButton(
                    icon = R.drawable.ic_dock_left,
                    contentDescription = "사이드바 줄이기",
                    onClick = onCollapse,
                    tint = MaterialTheme.colorScheme.secondary,
                    iconSize = 20,
                )
            }
        }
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
                DrawerRow(
                    icon = R.drawable.ic_folder,
                    label = server.name,
                    supporting = serverProtocolLabel(server),
                    selected = openServerId == server.id && pins.none { it.serverId == server.id && it.path == currentFolderPath },
                    onClick = { onNavigate(LibraryDestination.Folder(server.id)) },
                    onLongClick = { menuOpen = true },
                    onLongClickLabel = "편집 또는 삭제",
                    trailing = {
                        Box {
                            DalbitIconButton(
                                icon = R.drawable.ic_more_vert,
                                contentDescription = "${server.name} 더보기",
                                onClick = { menuOpen = true },
                                tint = if (openServerId == server.id && pins.none { it.serverId == server.id && it.path == currentFolderPath }) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    DalbitTheme.colors.textTertiary
                                },
                                iconSize = 18,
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
                    },
                )
            }
            DrawerRow(
                icon = R.drawable.ic_add,
                label = "네트워크 폴더 추가",
                selected = false,
                muted = true,
                onClick = onAddServer,
            )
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
                    val label = pinLabel(pin, server.name)
                    var menuOpen by remember(pin) { mutableStateOf(false) }
                    DrawerRow(
                        icon = R.drawable.ic_pin,
                        label = label,
                        supporting = server.name,
                        selected = openServerId == pin.serverId && currentFolderPath != null && pin.path == currentFolderPath,
                        onClick = { onOpenPin(pin) },
                        onLongClick = { menuOpen = true },
                        onLongClickLabel = "고정 해제",
                        trailing = {
                            Box {
                                DalbitIconButton(
                                    icon = R.drawable.ic_more_vert,
                                    contentDescription = "$label 더보기",
                                    onClick = { menuOpen = true },
                                    tint = DalbitTheme.colors.textTertiary,
                                    iconSize = 18,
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
                        },
                    )
                }
            }
        }
        DrawerRow(
            icon = R.drawable.ic_settings,
            label = "설정",
            selected = destination == LibraryDestination.Settings,
            onClick = { onNavigate(LibraryDestination.Settings) },
        )
    }
}

/** Collapsed 60 dp navigation rail for large screens; long-press menus stay available on servers and pins. */
@Composable
private fun LibraryRail(
    destination: LibraryDestination,
    servers: List<SmbServer>,
    pins: List<FolderPin>,
    currentFolderPath: String?,
    onNavigate: (LibraryDestination) -> Unit,
    onOpenDevice: () -> Unit,
    onAddServer: () -> Unit,
    onEditServer: (SmbServer) -> Unit,
    onRemoveServer: (SmbServer) -> Unit,
    onOpenPin: (FolderPin) -> Unit,
    onRemovePin: (FolderPin) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openServerId = (destination as? LibraryDestination.Folder)?.serverId
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(CollapsedDrawerWidth)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .dalbitFocusRing(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "사이드바 펼치기", onClick = onExpand),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_brand_mark),
                contentDescription = null,
                modifier = Modifier.size(28.dp).clip(RoundedCornerShape(7.dp)),
            )
        }
        DalbitIconButton(
            icon = R.drawable.ic_dock_left,
            contentDescription = "사이드바 펼치기",
            onClick = onExpand,
            tint = MaterialTheme.colorScheme.secondary,
            iconSize = 20,
        )
        Spacer(Modifier.size(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RailIconButton(
                icon = R.drawable.ic_schedule,
                contentDescription = "이어서 보기",
                selected = destination == LibraryDestination.ContinueWatching,
                onClick = { onNavigate(LibraryDestination.ContinueWatching) },
            )
            HorizontalDivider(
                modifier = Modifier.width(24.dp).padding(vertical = 6.dp),
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            RailIconButton(
                icon = R.drawable.ic_smartphone,
                contentDescription = "이 기기",
                selected = false,
                onClick = onOpenDevice,
            )
            servers.forEach { server ->
                var menuOpen by remember(server.id) { mutableStateOf(false) }
                Box {
                    RailIconButton(
                        icon = R.drawable.ic_folder,
                        contentDescription = server.name,
                        selected = openServerId == server.id && pins.none { it.serverId == server.id && it.path == currentFolderPath },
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
            RailIconButton(
                icon = R.drawable.ic_add,
                contentDescription = "네트워크 폴더 추가",
                selected = false,
                onClick = onAddServer,
            )
            val pinned = pins.filter { pin -> servers.any { it.id == pin.serverId } }
            if (pinned.isNotEmpty()) {
                HorizontalDivider(
                    modifier = Modifier.width(24.dp).padding(vertical = 6.dp),
                    thickness = 1.dp,
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
                pinned.forEach { pin ->
                    val server = servers.firstOrNull { it.id == pin.serverId } ?: return@forEach
                    val label = pinLabel(pin, server.name)
                    var menuOpen by remember(pin) { mutableStateOf(false) }
                    Box {
                        RailIconButton(
                            icon = R.drawable.ic_pin,
                            contentDescription = label,
                            selected = openServerId == pin.serverId && currentFolderPath != null && pin.path == currentFolderPath,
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
        }
        Spacer(Modifier.size(8.dp))
        RailIconButton(
            icon = R.drawable.ic_settings,
            contentDescription = "설정",
            selected = destination == LibraryDestination.Settings,
            onClick = { onNavigate(LibraryDestination.Settings) },
        )
    }
}

@Composable
private fun RailIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val railShape = RoundedCornerShape(9.dp)
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(railShape)
            .dalbitFocusRing(railShape)
            .combinedClickable(
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
            )
            .semantics {
                this.selected = selected
                this.contentDescription = contentDescription
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(railShape)
                .background(if (selected) DalbitTheme.colors.sidebarSelectionFill else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = if (selected) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/** Flat monochrome sidebar row (38 dp visual highlight inside a 48 dp touch target). */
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
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val rowShape = RoundedCornerShape(8.dp)
    val content = if (selected) colors.primary else colors.onSurfaceVariant
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(rowShape)
            .dalbitFocusRing(rowShape)
            .combinedClickable(
                role = Role.Tab,
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = onLongClickLabel,
            )
            .semantics { this.selected = selected }
            .padding(vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .clip(rowShape)
                .background(if (selected) DalbitTheme.colors.sidebarSelectionFill else Color.Transparent)
                .padding(start = 10.dp, end = if (trailing != null) 2.dp else 10.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    color = content,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else if (muted) FontWeight.Normal else FontWeight.Medium,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (supporting != null) {
                    Text(
                        supporting,
                        color = if (selected) colors.onSurfaceVariant else DalbitTheme.colors.textTertiary,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (badge != null) {
                Text(badge, color = content, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
            }
            trailing?.invoke()
        }
    }
}

/** The sidebar label of a pinned folder: its last path segment, or the server name for the share root. */
internal fun pinLabel(pin: FolderPin, serverName: String): String =
    pin.path.split('/').lastOrNull { it.isNotEmpty() } ?: serverName

/** Second line of the sidebar folder entry: protocol only, so private IPs never truncate there. */
internal fun serverProtocolLabel(server: SmbServer): String = when (server.protocol) {
    FolderProtocol.SMB -> "SMB"
    FolderProtocol.WEBDAV -> "WebDAV"
}

private val MediaIdBracketPattern = Regex("\\s*\\[(?:tvdb|tmdb|imdb)id[-=][^\\]]+\\]\\s*$", RegexOption.IGNORE_CASE)
private val SeasonFolderPattern = Regex(
    "^(season\\s*\\d+|s\\d{1,2}|시즌\\s*\\d+|specials?|ova|extras?)(?:\\s*\\(\\s*\\d{4}\\s*\\))?$",
    RegexOption.IGNORE_CASE,
)

private fun cleanFolderLabel(segment: String): String =
    segment.replace(MediaIdBracketPattern, "").trim().ifEmpty { segment }

/** "거실 NAS · 폴더명" (or "작품 / Season 01") for network media, "이 기기" for local files. */
internal fun locationLabel(uri: String, servers: List<SmbServer>): String {
    val parsed = Uri.parse(uri)
    val scheme = parsed.scheme?.lowercase()
    return when (scheme) {
        "smb", "dav", "davs" -> {
            val host = parsed.host.orEmpty().removePrefix("[").removeSuffix("]")
            val server = servers.firstOrNull {
                it.host.removePrefix("[").removeSuffix("]").equals(host, ignoreCase = true)
            }
            val name = server?.name ?: host
            val shareDepth = server?.share?.split('/')?.count { it.isNotEmpty() }
                ?: if (scheme == "smb") 1 else 0
            val folders = parsed.pathSegments.orEmpty()
                .drop(shareDepth)
                .dropLast(1)
                .filter { it.isNotEmpty() }
            if (folders.isEmpty()) {
                name
            } else {
                val last = folders.last()
                val label = if (SeasonFolderPattern.matches(last) && folders.size >= 2) {
                    "${cleanFolderLabel(folders[folders.lastIndex - 1])} / $last"
                } else {
                    cleanFolderLabel(last)
                }
                "$name · $label"
            }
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
