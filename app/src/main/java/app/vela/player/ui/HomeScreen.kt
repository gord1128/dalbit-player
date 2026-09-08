package app.vela.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.vela.player.playback.PlaybackState

@Composable
fun HomeScreen(
    state: PlaybackState,
    onOpenVideo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (state is PlaybackState.Ready) Color.Transparent else Color.Black
    Column(
        modifier = modifier.fillMaxSize().background(background),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            PlaybackState.Empty -> Button(onClick = onOpenVideo) {
                Text("영상 열기")
            }

            PlaybackState.Loading -> CircularProgressIndicator()

            is PlaybackState.Ready -> {
                Text(state.displayName, color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text("재생 엔진 준비 중", color = Color.LightGray)
            }

            is PlaybackState.Failed -> {
                Text(state.message, color = Color.White)
                Button(onClick = onOpenVideo) {
                    Text("다시 선택")
                }
            }
        }
    }
}
