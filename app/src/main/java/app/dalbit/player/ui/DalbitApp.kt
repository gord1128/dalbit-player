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
) {
    val shader by viewModel.shader.collectAsState()
    val deband by viewModel.deband.collectAsState()
    val state by viewModel.state.collectAsState()
    val timeline by viewModel.timeline.collectAsState()
    val controlError by viewModel.controlError.collectAsState()
    val tracks by viewModel.tracks.collectAsState()
    val subtitleFolderAccess by viewModel.subtitleFolderAccess.collectAsState()
    val subtitleControls by viewModel.subtitleControls.collectAsState()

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
                currentShader = shader,
                onSelectShader = viewModel::selectShader,
                debandEnabled = deband,
                onToggleDeband = viewModel::setDeband,
                onOpenVideo = onOpenVideo,
                onTogglePlayback = viewModel::togglePlayback,
                timeline = timeline,
                onSeekTo = viewModel::seekTo,
                onReplay = viewModel::replay,
                controlError = controlError,
                onSubtitlePositionChange = viewModel::setSubtitlePosition,
                onToggleFullscreen = onToggleFullscreen,
                onBrightnessChange = onBrightnessChange,
                onVolumeChange = onVolumeChange,
                onVolumeRelative = onVolumeRelative,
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
