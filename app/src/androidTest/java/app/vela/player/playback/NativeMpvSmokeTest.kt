package app.vela.player.playback

import android.graphics.SurfaceTexture
import android.view.Surface
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeMpvSmokeTest {
    @Test
    fun initializes_pinned_libmpv_on_device() {
        try {
            assertTrue("pinned libmpv should initialize", NativeMpv.initialize())
        } finally {
            NativeMpv.destroy()
        }
    }

    @Test
    fun initializes_with_a_surface_attached_before_engine_start() {
        val texture = SurfaceTexture(0)
        val surface = Surface(texture)

        try {
            assertTrue("surface should attach before initialization", NativeMpv.attachSurface(surface))
            assertTrue("pinned libmpv should initialize with the surface", NativeMpv.initialize())
        } finally {
            NativeMpv.destroy()
            surface.release()
            texture.release()
        }
    }
}
