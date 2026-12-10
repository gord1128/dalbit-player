package app.dalbit.player.update

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class UpdateViewModelTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `404 means no release yet and up to date`() = runBlocking {
        val viewModel = UpdateViewModel(context, feed = FeedFetcher { FeedResponse.NotFound })
        viewModel.checkOnce()
        assertEquals(UpdateState.UpToDate, viewModel.state.value)
    }

    @Test
    fun `newer release becomes available`() = runBlocking {
        val viewModel = UpdateViewModel(
            context,
            feed = FeedFetcher {
                FeedResponse.Body(
                    """
                    {"tag_name": "v9.9.9", "html_url": "https://example.com", "body": null,
                     "assets": [{"name": "dalbit.apk", "browser_download_url": "https://example.com/dalbit.apk", "size": 1}]}
                    """
                )
            },
        )
        viewModel.checkOnce()
        val state = viewModel.state.value
        assertTrue(state is UpdateState.Available)
        assertEquals("9.9.9", (state as UpdateState.Available).release.version)
    }

    @Test
    fun `unparseable tag fails`() = runBlocking {
        val viewModel = UpdateViewModel(
            context,
            feed = FeedFetcher {
                FeedResponse.Body(
                    """
                    {"tag_name": "v1.0.0-beta", "html_url": "https://example.com",
                     "assets": [{"name": "dalbit.apk", "browser_download_url": "https://example.com/dalbit.apk", "size": 1}]}
                    """
                )
            },
        )
        viewModel.checkOnce()
        assertEquals(UpdateState.Failed(UpdateFeed.INVALID_VERSION, null), viewModel.state.value)
    }
}
