package app.vela.player.ui

import android.view.Surface
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import app.vela.player.playback.PlayerViewModel

@Composable
fun VelaApp(
    viewModel: PlayerViewModel,
    onOpenVideo: () -> Unit,
    onSurfaceCreated: (Surface) -> Unit,
    onSurfaceDestroyed: () -> Unit,
    onSurfaceResized: (Int, Int) -> Unit,
    onToggleFullscreen: () -> Unit = {},
    onBrightnessChange: (Float) -> Unit = {},
    onVolumeChange: (Float) -> Unit = {},
    onVolumeRelative: (Float) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()
    val timeline by viewModel.timeline.collectAsState()
    val controlError by viewModel.controlError.collectAsState()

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
                onOpenVideo = onOpenVideo,
                onTogglePlayback = viewModel::togglePlayback,
                timeline = timeline,
                onSeekTo = viewModel::seekTo,
                onReplay = viewModel::replay,
                controlError = controlError,
                onSubtitleMarginChange = viewModel::setSubtitleMarginY,
                onToggleFullscreen = onToggleFullscreen,
                onBrightnessChange = onBrightnessChange,
                onVolumeChange = onVolumeChange,
                onVolumeRelative = onVolumeRelative,
            )
        }
    }
}
