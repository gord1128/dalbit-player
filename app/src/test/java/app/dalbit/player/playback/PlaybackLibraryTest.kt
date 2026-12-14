package app.dalbit.player.playback

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `migrateKey moves progress, settings and thumbnail to the new key and survives a reload`() {
        val oldKey = "smb://nas/share/old.mkv"
        val newKey = "smb://nas/share/new.mkv"
        val settings = MediaSettings(
            subtitle = "id:2",
            secondarySubtitle = "uri:content://s/2",
            externalSubtitles = listOf(ExternalSubtitle("content://s/1", "a.srt")),
            subtitleStyles = mapOf("uri:content://s/1" to SubtitleStyle(delay = 1.0, encoding = SubtitleEncoding.Korean)),
        )
        PlaybackLibrary(context).save(
            RecentMedia(
                key = oldKey,
                uri = oldKey,
                name = "old.mkv",
                positionSeconds = 120.0,
                durationSeconds = 1_440.0,
                completed = true,
                persistentAccess = true,
                updatedAt = 5_000L,
                settings = settings,
                thumbnailPath = "/cache/thumbs/old.jpg",
            ),
        )

        val library = PlaybackLibrary(context)
        library.migrateKey(oldKey, newKey, newKey, "new.mkv")

        assertNull(library.find(oldKey))
        assertEquals(listOf(newKey), library.recent().map { it.key })
        val reloaded = PlaybackLibrary(context).find(newKey)
        assertNotNull(reloaded)
        assertEquals(newKey, reloaded!!.uri)
        assertEquals("new.mkv", reloaded.name)
        assertEquals(120.0, reloaded.positionSeconds, 0.0)
        assertEquals(1_440.0, reloaded.durationSeconds!!, 0.0)
        assertTrue(reloaded.completed)
        assertTrue(reloaded.persistentAccess)
        assertEquals(settings, reloaded.settings)
        assertEquals("/cache/thumbs/old.jpg", reloaded.thumbnailPath)
    }

    @Test
    fun `migrateKey keeps an existing new-key record with progress and adopts the old thumbnail`() {
        val oldKey = "smb://nas/share/old.mkv"
        val newKey = "smb://nas/share/new.mkv"
        val library = PlaybackLibrary(context)
        library.save(
            RecentMedia(key = newKey, uri = newKey, name = "new.mkv", positionSeconds = 300.0, updatedAt = 9_000L),
        )
        library.save(
            RecentMedia(
                key = oldKey,
                uri = oldKey,
                name = "old.mkv",
                positionSeconds = 10.0,
                updatedAt = 1_000L,
                thumbnailPath = "/cache/thumbs/old.jpg",
            ),
        )

        library.migrateKey(oldKey, newKey, newKey, "new.mkv")

        assertNull(library.find(oldKey))
        val kept = library.find(newKey)!!
        assertEquals(300.0, kept.positionSeconds, 0.0)
        assertEquals(9_000L, kept.updatedAt)
        assertEquals("/cache/thumbs/old.jpg", kept.thumbnailPath)
    }

    @Test
    fun `migrateKey thumbnail override replaces the migrated thumbnail`() {
        val oldKey = "smb://nas/share/old.mkv"
        val newKey = "smb://nas/share/new.mkv"
        val library = PlaybackLibrary(context)
        library.save(
            RecentMedia(key = oldKey, uri = oldKey, name = "old.mkv", thumbnailPath = "/cache/thumbs/old.jpg"),
        )

        library.migrateKey(oldKey, newKey, newKey, "new.mkv", thumbnailPath = "/cache/thumbs/rekeyed.jpg")

        assertEquals("/cache/thumbs/rekeyed.jpg", library.find(newKey)!!.thumbnailPath)
    }

    @Test
    fun `migrateKey unhides a hidden old key`() {
        val oldKey = "smb://nas/share/old.mkv"
        val newKey = "smb://nas/share/new.mkv"
        val library = PlaybackLibrary(context)
        library.save(RecentMedia(key = oldKey, uri = oldKey, name = "old.mkv"))
        library.remove(oldKey)
        assertEquals(emptyList<String>(), library.recent().map { it.key })

        library.migrateKey(oldKey, newKey, newKey, "new.mkv")

        assertNull(library.find(oldKey))
        assertEquals(listOf(newKey), library.recent().map { it.key })
    }

    @Test
    fun `migrateKey does nothing when the old key is missing`() {
        val library = PlaybackLibrary(context)

        library.migrateKey(
            "smb://nas/share/gone.mkv",
            "smb://nas/share/new.mkv",
            "smb://nas/share/new.mkv",
            "new.mkv",
        )

        assertNull(library.find("smb://nas/share/gone.mkv"))
        assertNull(library.find("smb://nas/share/new.mkv"))
        assertEquals(emptyList<String>(), library.recent().map { it.key })
    }
}
