package app.dalbit.player.playback

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class ShaderManagerTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun testShaderCommandGeneration() {
        val manager = ShaderManager(context)
        val command = manager.buildGlslShadersProperty(ShaderPreset.FSR)
        assertTrue(command.contains("FSR.glsl"))
    }

    @Test
    fun testAnime4kShaderCommandGeneration() {
        val manager = ShaderManager(context)
        val command = manager.buildGlslShadersProperty(ShaderPreset.Anime4K)
        assertTrue(command.contains("Anime4K_ModeA_Fast.glsl"))
    }

    @Test
    fun testSgsrShaderCommandGeneration() {
        val manager = ShaderManager(context)
        val command = manager.buildGlslShadersProperty(ShaderPreset.SGSR)
        assertTrue(command.contains("SGSR.glsl"))
    }

    @Test
    fun testAnime4kPureShaderCommandGeneration() {
        val manager = ShaderManager(context)
        val command = manager.buildGlslShadersProperty(ShaderPreset.Anime4KPure)
        assertTrue(command.contains("Anime4K_4K_Pure.glsl"))
    }

    @Test
    fun testArtCnnShaderCommandGeneration() {
        val manager = ShaderManager(context)
        val command = manager.buildGlslShadersProperty(ShaderPreset.ArtCNN)
        assertTrue(command.contains("ArtCNN_C4F16.glsl"))
    }

    @Test
    fun testNoneShaderCommandGeneration() {
        val manager = ShaderManager(context)
        val command = manager.buildGlslShadersProperty(ShaderPreset.None)
        assertEquals("", command)
    }

    @Test
    fun testApplyShaderCallsNativeBridge() {
        val mockBridge = object : NativeMpvBridge {
            val options = mutableMapOf<String, String>()
            override fun initialize(): Boolean = true
            override fun load(uri: String): Boolean = true
            override fun setPaused(paused: Boolean): Boolean = true
            override fun attachSurface(surface: android.view.Surface): Boolean = true
            override fun resizeSurface(width: Int, height: Int): Boolean = true
            override fun detachSurface() {}
            override fun destroy() {}
            override fun playbackStatus(): PlaybackStatus = PlaybackStatus.Playing
            override fun setOption(name: String, value: String): Boolean {
                options[name] = value
                return true
            }
        }

        val manager = ShaderManager(context, mockBridge)
        val applied = manager.applyShader(ShaderPreset.FSR, deband = true)
        assertTrue(applied)
        assertTrue(mockBridge.options["glsl-shaders"]?.contains("FSR.glsl") == true)
        assertEquals("yes", mockBridge.options["deband"])
    }
}
