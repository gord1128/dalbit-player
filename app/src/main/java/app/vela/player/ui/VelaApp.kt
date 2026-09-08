package app.vela.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.vela.player.playback.PlayerViewModel

@Composable
fun VelaApp(
    viewModel: PlayerViewModel,
    onOpenVideo: () -> Unit,
) {
    val state by viewModel.state.collectAsState()

    MaterialTheme {
        HomeScreen(state = state, onOpenVideo = onOpenVideo)
    }
}
