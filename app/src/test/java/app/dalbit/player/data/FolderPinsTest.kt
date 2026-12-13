package app.dalbit.player.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class FolderPinsTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val store: SmbServerStore get() = SmbServerStore(context)

    private fun server(id: String, name: String, host: String = "nas.local", share: String = "Storage") =
        SmbServer(id = id, name = name, host = host, port = 445, share = share, username = "user")

    @Test
    fun `pins persist in order and ignore slash and duplicates`() {
        store.addPin("nas", "")
        store.addPin("nas", "video/")
        store.addPin("nas", "video")

        val expected = listOf(FolderPin("nas", ""), FolderPin("nas", "video"))
        assertEquals(expected, store.pins())
        // A fresh store reads the same preferences, so the pins survive an app restart.
        assertEquals(expected, SmbServerStore(context).pins())

        store.removePin("nas", "video")
        assertEquals(listOf(FolderPin("nas", "")), store.pins())
    }

    @Test
    fun `removing a server removes only its pins`() {
        store.save(server("nas", "NAS"))
        store.save(server("pc", "PC", host = "pc.local", share = "Media"))
        store.addPin("nas", "video")
        store.addPin("pc", "")

        store.remove("nas")

        assertEquals(listOf(FolderPin("pc", "")), store.pins())
        assertEquals(listOf("pc"), store.all().map { it.id })
    }
}
