package app.dalbit.player.ui

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.dalbit.player.playback.PlaybackState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun empty_state_shows_open_video_action() {
        composeRule.setContent {
            HomeScreen(
                state = PlaybackState.Empty,
                onOpenVideo = {},
            )
        }

        composeRule.onNodeWithText("이 기기에서 열기").assertExists().assertHasClickAction()
    }

    @Test
    fun ready_state_shows_player_controls() {
        composeRule.setContent {
            HomeScreen(
                state = PlaybackState.Ready(
                    uri = android.net.Uri.parse("content://media/external/video/media/42"),
                    displayName = "sample.mp4",
                    isPlaying = false,
                ),
                onOpenVideo = {},
            )
        }

        composeRule.onNodeWithContentDescription("뒤로").assertExists().assertHasClickAction()
        composeRule.onNodeWithContentDescription("화면 잠금").assertExists().assertHasClickAction()
    }
}
