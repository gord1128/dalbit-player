package app.dalbit.player.playback

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThumbnailStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    private var now = 1_000L

    private fun store(maxBytes: Long = 50L * 1024 * 1024) =
        ThumbnailStore(File(temp.root, "thumbs"), maxBytes = maxBytes, clock = { now })

    /** What mpv writes: a full-size PNG frame. */
    private fun ThumbnailStore.frame(width: Int = 1920, height: Int = 1080): File {
        val file = newFrameFile()
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 0, it) }
        return file
    }

    @Test
    fun `a frame becomes a 960px wide thumbnail and the raw frame is deleted`() {
        val store = store()
        val frame = store.frame()

        val path = store.finish("video-a", frame)

        assertNotNull(path)
        assertFalse(frame.exists())
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        assertEquals(960, bounds.outWidth)
        assertEquals(540, bounds.outHeight)
    }

    @Test
    fun `a new capture of the same video gets a new name and replaces the old file`() {
        val store = store()
        val first = store.finish("video-a", store.frame())!!
        now += 5_000
        val second = store.finish("video-a", store.frame())!!

        assertNotEquals(first, second)
        assertFalse(File(first).exists())
        assertTrue(File(second).exists())
    }

    @Test
    fun `an unreadable frame yields no thumbnail`() {
        val store = store()
        val frame = store.newFrameFile().apply { writeText("not an image") }

        assertNull(store.finish("video-a", frame))
        assertFalse(frame.exists())
    }

    @Test
    fun `trimming drops the oldest thumbnails first`() {
        val unlimited = store()
        val old = unlimited.finish("old", unlimited.frame())!!
        File(old).setLastModified(10_000)
        now += 1
        val recent = unlimited.finish("recent", unlimited.frame())!!
        File(recent).setLastModified(20_000)

        store(maxBytes = File(recent).length()).trim()

        assertFalse(File(old).exists())
        assertTrue(File(recent).exists())
    }

    @Test
    fun `remove ignores paths outside the thumbnail folder`() {
        val store = store()
        val outside = temp.newFile("keep.jpg")

        store.remove(outside.path)

        assertTrue(outside.exists())
    }

    @Test
    fun `rekey renames the thumbnail and a later capture of the new key replaces it`() {
        val store = store()
        val old = store.finish("video-old", store.frame())!!
        val renamed = store.rekey(old, "video-new")

        assertNotNull(renamed)
        assertFalse(File(old).exists())
        assertTrue(File(renamed!!).exists())

        now += 5_000
        val fresh = store.finish("video-new", store.frame())!!
        assertFalse(File(renamed).exists())
        assertTrue(File(fresh).exists())
    }

    @Test
    fun `rekey rejects missing and outside paths`() {
        val store = store()
        val outside = temp.newFile("keep.jpg")

        assertNull(store.rekey(null, "video-new"))
        assertNull(store.rekey(outside.path, "video-new"))
        assertNull(store.rekey(File(temp.root, "thumbs/missing.jpg").path, "video-new"))
        assertTrue(outside.exists())
    }
}
