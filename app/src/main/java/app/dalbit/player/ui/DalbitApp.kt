package app.dalbit.player.ui

import android.view.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.dalbit.player.playback.PlayerViewModel

@Composable
fun DalbitApp(
    viewModel: PlayerViewModel,
    onOpenVideo: () -> Unit,
    onOpenSubtitle: () -> Unit,
    onAllowSubtitleFolder: () -> Unit,
    onSurfaceCreated: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onSurfaceResized: (Int, Int) -> Unit,
    onToggleFullscreen: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onVolumeRelative: (Float) -> Unit = {},
    currentVolume: () -> Float = { 1.0f },
) {
    val shader by viewModel.shader.collectAsState()
    val deband by viewModel.deband.collectAsState()
    val state by viewModel.state.collectAsState()
    val timeline by viewModel.timeline.collectAsState()
    val controlError by viewModel.controlError.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    val subtitleFolderAccess by viewModel.subtitleFolderAccess.collectAsState()
    val subtitleControls by viewModel.subtitleControls.collectAsState()
    val options by viewModel.options.collectAsState()
    val mediaInfo by viewModel.mediaInfo.collectAsState()
    val recent by viewModel.recent.collectAsState()

    MaterialTheme {
        Box(Modifier.fillMaxSize()) {
            VideoSurface(
                onSurfaceCreated = onSurfaceCreated,
                onSurfaceDestroyed = onSurfaceDestroyed,
                onSurfaceResized = onSurfaceResized,
                modifier = Modifier.fillMaxSize(),
            )
            HomeScreen(
                state = state,
                options = options,
                mediaInfo = mediaInfo,
                recent = recent,
                onOpenVideo = onOpenVideo,
                onCloseMedia = viewModel::closeMedia,
                onOpenRecent = viewModel::openRecent,
                onRemoveRecent = viewModel::removeRecent,
                currentShader = shader,
                onSelectShader = viewModel::selectShader,
                debandEnabled = deband,
                onToggleDeband = viewModel::setDeband,
                onTogglePlayback = viewModel::togglePlayback,
                timeline = timeline,
                onSeekTo = viewModel::seekTo,
                onReplay = viewModel::replay,
                controlError = controlError,
                onDismissError = viewModel::dismissControlError,
                onSubtitlePositionChange = viewModel::setSubtitlePosition,
                onToggleFullscreen = onToggleFullscreen,
                onToggleSubtitles = viewModel::toggleSubtitles,
                onCycleFit = viewModel::cycleFit,
                onBrightnessChange = onBrightnessChange,
                onVolumeChange = onVolumeChange,
                currentVolume = currentVolume,
                onVolumeRelative = onVolumeRelative,
                onSelectSpeed = viewModel::setSpeed,
                onAudioDelayChange = viewModel::setAudioDelay,
                onVolumePercentChange = viewModel::setVolume,
                onRefreshMediaInfo = viewModel::refreshMediaInfo,
                audioTracks = tracks.filter { it.type == "audio" },
                onSelectAudioTrack = viewModel::selectAudioTrack,
                subTracks = tracks.filter { it.type == "sub" },
                onSelectSubTrack = viewModel::selectSubtitleTrack,
                onOpenSubtitle = onOpenSubtitle,
                subtitleFolderAccess = subtitleFolderAccess,
                onAllowSubtitleFolder = onAllowSubtitleFolder,
                subtitleControls = subtitleControls,
                onSubDelayChange = viewModel::setSubtitleDelay,
                onSelectEncoding = viewModel::setSubtitleEncoding,
            )
        }
    }
}
