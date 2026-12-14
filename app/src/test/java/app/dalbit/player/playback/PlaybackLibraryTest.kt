package app.dalbit.player.playback

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class PlaybackLibraryTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `media settings survive a round trip through a new instance`() {
        val settings = MediaSettings(
            subtitle = "uri:content://s/1",
            secondarySubtitle = "uri:content://s/2",
            externalSubtitles = listOf(ExternalSubtitle("content://s/1", "a.srt")),
            subtitleStyles = mapOf(
                "uri:content://s/1" to SubtitleStyle(delay = 1.5, encoding = SubtitleEncoding.Korean),
            ),
        )
        val media = RecentMedia(key = "content://v/1", uri = "content://v/1", name = "a.mkv", settings = settings)

        PlaybackLibrary(context).save(media)

        val reloaded = PlaybackLibrary(context).find("content://v/1")
        assertNotNull(reloaded)
        assertEquals(settings, reloaded!!.settings)
    }

    @Test
    fun `an explicit Fit survives a reload while the legacy implicit Fit follows the default`() {
        val library = PlaybackLibrary(context)
        library.save(RecentMedia(key = "content://v/fit", uri = "content://v/fit", name = "a.mkv",
            settings = MediaSettings(fit = VideoFit.Fit)))
        assertEquals(VideoFit.Fit, PlaybackLibrary(context).find("content://v/fit")!!.settings.fit)
        library.save(RecentMedia(key = "content://v/none", uri = "content://v/none", name = "b.mkv"))
        assertNull(PlaybackLibrary(context).find("content://v/none")!!.settings.fit)
    }

    @Test
    fun `save keeps only the 300 most recently updated records`() {
        val library = PlaybackLibrary(context)
        repeat(305) { index ->
            library.save(
                RecentMedia(
                    key = "content://v/$index",
                    uri = "content://v/$index",
                    name = "video$index.mkv",
                    updatedAt = 1_000L + index,
                ),
            )
        }

        val reloaded = PlaybackLibrary(context)
        repeat(5) { index -> assertNull(reloaded.find("content://v/$index")) }
        repeat(300) { offset -> assertNotNull(reloaded.find("content://v/${offset + 5}")) }
        var present = 0
        repeat(305) { index -> if (reloaded.find("content://v/$index") != null) present += 1 }
        assertEquals(300, present)
    }

    @Test
    fun `blank stored subtitle key decodes to auto`() {
        val record = JSONObject()
            .put("uri", "content://v/blank")
            .put("name", "blank.mkv")
            .put("settings", JSONObject().put("subtitle", ""))
        context.getSharedPreferences("playback-library-v1", Context.MODE_PRIVATE).edit()
            .putString("media", JSONArray().put(record).toString())
            .commit()

        val media = PlaybackLibrary(context).find("content://v/blank")

        assertNotNull(media)
        assertEquals("auto", media!!.settings.subtitle)
    }
}
