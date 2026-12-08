package app.dalbit.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.dalbit.player.playback.MediaInfo
import app.dalbit.player.playback.MediaTrack
import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.playback.SubtitleControls
import app.dalbit.player.playback.SubtitleEncoding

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
    mediaUri: String? = null,
    displayName: String? = null,
    mediaInfo: MediaInfo? = null,
    onRefreshMediaInfo: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = isOpen,
        enter = slideInHorizontally(initialOffsetX = { it }),
        exit = slideOutHorizontally(targetOffsetX = { it }),
        modifier = modifier
    ) {
        var selectedTab by remember { mutableStateOf(InspectorTab.Video) }

        val drawerShape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
        Box(
            modifier = Modifier
                .width(360.dp)
                .fillMaxHeight()
                .clip(drawerShape)
                .background(Color(0xEE16161A)) // Dark acrylic glass
                .border(width = 1.dp, color = Color(0x24FFFFFF), shape = drawerShape)
                // Keep taps on the drawer from reaching the gesture overlay behind it.
                .pointerInput(Unit) { detectTapGestures { } }
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header with title and close button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "인스펙터 (Inspector)",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0x26FFFFFF))
                            .clickable(onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("✕", color = Color.White, fontSize = 13.sp)
                    }
                }

                // 4-Tab Navigation Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    InspectorTab.entries.forEach { tab ->
                        val isSelected = tab == selectedTab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) Color.White else Color(0x1AFFFFFF))
                                .clickable { selectedTab = tab }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab.title,
                                color = if (isSelected) Color(0xFF16161A) else Color.White,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color(0x1AFFFFFF), thickness = 1.dp)

                // Tab Content View
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        InspectorTab.Video -> VideoTabContent(
                            currentShader = currentShader,
                            onSelectShader = onSelectShader,
                            debandEnabled = debandEnabled,
                            onToggleDeband = onToggleDeband,
                            currentSpeed = currentSpeed,
                            onSelectSpeed = onSelectSpeed
                        )
                        InspectorTab.Audio -> AudioTabContent(
                            audioTracks = audioTracks,
                            selectedTrackId = selectedAudioTrackId,
                            onSelectTrack = onSelectAudioTrack,
                            audioDelaySeconds = audioDelaySeconds,
                            onAudioDelayChange = onAudioDelayChange,
                            volumePercent = volumePercent,
                            onVolumePercentChange = onVolumePercentChange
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
                            onSelectEncoding = onSelectEncoding
                        )
                        InspectorTab.Info -> InfoTabContent(
                            mediaUri = mediaUri,
                            displayName = displayName,
                            mediaInfo = mediaInfo,
                            onRefreshMediaInfo = onRefreshMediaInfo
                        )
                    }
                }
            }
        }
    }
}
