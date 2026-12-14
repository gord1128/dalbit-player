package app.dalbit.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.unit.dp
import app.dalbit.player.R
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.MediaTrack
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.SubtitleControls
import app.dalbit.player.playback.SubtitleEncoding
import app.dalbit.player.playback.VideoFit
import app.dalbit.player.ui.theme.DalbitTheme
import app.dalbit.player.ui.theme.LocalReduceMotion

/** The player keeps its bottom controls clear of the open drawer by this width. */
val InspectorDrawerWidth = 380.dp

@Composable
fun QuickInspectorDrawer(
    isOpen: Boolean,
    onClose: () -> Unit,
    currentShader: ShaderPreset = ShaderPreset.None,
    onSelectShader: (ShaderPreset) -> Unit = {},
    debandEnabled: Boolean = false,
    onToggleDeband: (Boolean) -> Unit = {},
    currentSpeed: Double = 1.0,
    onSelectSpeed: (Double) -> Unit = {},
    audioTracks: List<MediaTrack> = emptyList(),
    selectedAudioTrackId: Long? = null,
    onSelectAudioTrack: (Long) -> Unit = {},
    audioDelaySeconds: Double = 0.0,
    onAudioDelayChange: (Double) -> Unit = {},
    volumePercent: Int = 100,
    onVolumePercentChange: (Int) -> Unit = {},
    subTracks: List<MediaTrack> = emptyList(),
    selectedSubTrackId: Long? = null,
    onSelectSubTrack: (Long?) -> Unit = {},
    onOpenSubtitle: () -> Unit = {},
    subtitleFolderAccess: Boolean = true,
    onAllowSubtitleFolder: () -> Unit = {},
    subtitleControls: SubtitleControls = SubtitleControls(),
    onSubDelayChange: (Double) -> Unit = {},
    onSelectEncoding: (SubtitleEncoding) -> Unit = {},
    secondarySubTrackId: Long? = null,
    onSelectSecondarySubTrack: (Long?) -> Unit = {},
    subtitleScale: Double = 1.0,
    onSubtitleScaleChange: (Double) -> Unit = {},
    mediaUri: String? = null,
    displayName: String? = null,
    mediaInfo: MediaInfo? = null,
    onRefreshMediaInfo: () -> Unit = {},
    modifier: Modifier = Modifier,
    currentFit: VideoFit = VideoFit.Fit,
    onSelectFit: (VideoFit) -> Unit = {},
    initialTab: InspectorTab = InspectorTab.Video,
    shaderFallbackNotice: String? = null,
    hardwareDecoding: Boolean = true,
    onToggleHardwareDecoding: (Boolean) -> Unit = {},
    audioPassthrough: Boolean = false,
    passthroughAvailable: Boolean = true,
    onToggleAudioPassthrough: (Boolean) -> Unit = {},
    loopFile: Boolean = false,
    onToggleLoopFile: (Boolean) -> Unit = {},
    spdifOutput: () -> Boolean = { false },
    statsOverlayVisible: Boolean = false,
    onToggleStatsOverlay: (Boolean) -> Unit = {},
    /** Maps the media URI host to the user's server name for the 정보 tab; empty leaves the host. */
    serverNameFor: (String) -> String? = { null },
    selectedTab: InspectorTab? = null,
    onSelectTab: ((InspectorTab) -> Unit)? = null,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val bottomSheetMode = maxWidth < 600.dp
        val reduceMotion = LocalReduceMotion.current
        val dismissDragPx = with(LocalDensity.current) { 72.dp.toPx() }
        AnimatedVisibility(
            visible = isOpen,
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
            var internalTab by remember(initialTab) { mutableStateOf(initialTab) }
            val activeTab = selectedTab ?: internalTab

            LaunchedEffect(Unit) {
                onRefreshMediaInfo()
            }

            val sheetShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
            val panelContent: @Composable (Modifier) -> Unit = { colModifier ->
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
                                .padding(start = 20.dp, end = 8.dp, top = if (bottomSheetMode) 6.dp else 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "재생 설정",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            DalbitIconButton(
                                icon = R.drawable.ic_close,
                                contentDescription = "재생 설정 닫기",
                                onClick = onClose,
                                tint = MaterialTheme.colorScheme.secondary,
                                iconSize = 20,
                            )
                        }
                    }

                    SegmentedChoice(
                        options = InspectorTab.entries,
                        selected = activeTab,
                        label = { tab ->
                            when (tab) {
                                InspectorTab.Video -> "영상"
                                else -> tab.title
                            }
                        },
                        onSelect = { tab ->
                            if (onSelectTab != null) onSelectTab(tab) else internalTab = tab
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    )

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (activeTab) {
                            InspectorTab.Video -> VideoTabContent(
                                currentShader = currentShader,
                                onSelectShader = onSelectShader,
                                debandEnabled = debandEnabled,
                                onToggleDeband = onToggleDeband,
                                currentSpeed = currentSpeed,
                                onSelectSpeed = onSelectSpeed,
                                currentFit = currentFit,
                                onSelectFit = onSelectFit,
                                mediaInfo = mediaInfo,
                                shaderFallbackNotice = shaderFallbackNotice,
                                hardwareDecoding = hardwareDecoding,
                                onToggleHardwareDecoding = onToggleHardwareDecoding,
                                loopFile = loopFile,
                                onToggleLoopFile = onToggleLoopFile,
                            )
                            InspectorTab.Audio -> AudioTabContent(
                                audioTracks = audioTracks,
                                selectedTrackId = selectedAudioTrackId,
                                onSelectTrack = onSelectAudioTrack,
                                audioDelaySeconds = audioDelaySeconds,
                                onAudioDelayChange = onAudioDelayChange,
                                volumePercent = volumePercent,
                                onVolumePercentChange = onVolumePercentChange,
                                passthroughEnabled = audioPassthrough,
                                passthroughAvailable = passthroughAvailable,
                                onTogglePassthrough = onToggleAudioPassthrough,
                                spdifOutput = spdifOutput,
                            )
                            InspectorTab.Subtitles -> SubtitlesTabContent(
                                subTracks = subTracks,
                                selectedSubId = selectedSubTrackId,
                                onSelectSub = onSelectSubTrack,
                                onOpenSubtitle = onOpenSubtitle,
                                subtitleFolderAccess = subtitleFolderAccess,
                                onAllowSubtitleFolder = onAllowSubtitleFolder,
                                controls = subtitleControls,
                                onSubDelayChange = onSubDelayChange,
                                onSelectEncoding = onSelectEncoding,
                                secondarySubId = secondarySubTrackId,
                                onSelectSecondary = onSelectSecondarySubTrack,
                                subtitleScale = subtitleScale,
                                onSubtitleScaleChange = onSubtitleScaleChange,
                            )
                            InspectorTab.Info -> InfoTabContent(
                                mediaUri = mediaUri,
                                displayName = displayName,
                                mediaInfo = mediaInfo,
                                onRefreshMediaInfo = onRefreshMediaInfo,
                                statsOverlayVisible = statsOverlayVisible,
                                onToggleStatsOverlay = onToggleStatsOverlay,
                                serverNameFor = serverNameFor,
                            )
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
                    panelContent(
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
                        // Keep taps on the drawer from reaching the gesture overlay behind it.
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )
                    panelContent(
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
