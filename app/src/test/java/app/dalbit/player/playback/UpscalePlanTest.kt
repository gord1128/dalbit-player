package app.dalbit.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpscalePlanTest {

    @Test
    fun `anime4k doubles 1080p then the shader downscales to the 1440p screen`() {
        val plan = computeUpscalePlan(ShaderPreset.Anime4K, 1920, 1080, 2560, 1440)

        assertTrue(plan.applied)
        assertEquals(listOf(3840 to 2160, 2560 to 1440), plan.steps.sizes())
        assertEquals("1920×1080 → 2560×1440", plan.resolutionText)
        assertEquals("Anime4K 2배(3840×2160) 후 축소", plan.supportingText)
    }

    @Test
    fun `anime4k reaches 1440p from 720p with one CNN pass`() {
        val plan = computeUpscalePlan(ShaderPreset.Anime4K, 1280, 720, 2560, 1440)

        assertTrue(plan.applied)
        assertEquals(listOf(2560 to 1440), plan.steps.sizes())
        assertEquals("1280×720 → 2560×1440", plan.resolutionText)
    }

    @Test
    fun `anime4k runs two CNN passes around the x4 pre-downscale for 480p`() {
        val plan = computeUpscalePlan(ShaderPreset.Anime4K, 854, 480, 2560, 1440)

        assertTrue(plan.applied)
        assertEquals(listOf(1708 to 960, 1280 to 720, 2560 to 1440), plan.steps.sizes())
        assertEquals("854×480 → 2560×1440", plan.resolutionText)
    }

    @Test
    fun `anime4k runs two CNN passes for 360p`() {
        val plan = computeUpscalePlan(ShaderPreset.Anime4K, 640, 360, 2560, 1440)

        assertTrue(plan.applied)
        assertEquals(listOf(1280 to 720, 2560 to 1440), plan.steps.sizes())
        assertEquals("640×360 → 2560×1440", plan.resolutionText)
    }

    @Test
    fun `anime4k does nothing but restore when the output is not 1 point 2 times larger`() {
        val plan = computeUpscalePlan(ShaderPreset.Anime4K, 3840, 2160, 2560, 1440)

        assertFalse(plan.applied)
        assertEquals(emptyList<UpscaleStep>(), plan.steps)
        assertEquals("셰이더 미적용", plan.resolutionText)
    }

    @Test
    fun `fsr reaches the output when it is within twice the source`() {
        val plan = computeUpscalePlan(ShaderPreset.FSR, 1920, 1080, 2560, 1440)

        assertTrue(plan.applied)
        assertEquals(listOf(2560 to 1440), plan.steps.sizes())
        assertEquals("1920×1080 → 2560×1440", plan.resolutionText)
    }

    @Test
    fun `fsr caps each dimension at twice the source`() {
        val plan = computeUpscalePlan(ShaderPreset.FSR, 854, 480, 2560, 1440)

        assertTrue(plan.applied)
        assertEquals(listOf(1708 to 960), plan.steps.sizes())
        assertEquals("854×480 → 2560×1440", plan.resolutionText)
        assertEquals("FSR 1708×960 후 mpv 확대", plan.supportingText)
    }

    @Test
    fun `fsr stays off when the output area is not larger`() {
        val plan = computeUpscalePlan(ShaderPreset.FSR, 1920, 1080, 1920, 1080)

        assertFalse(plan.applied)
        assertEquals("셰이더 미적용", plan.resolutionText)
    }

    @Test
    fun `no shader leaves the whole scaling to mpv`() {
        val plan = computeUpscalePlan(ShaderPreset.None, 1920, 1080, 2560, 1440)

        assertFalse(plan.applied)
        assertEquals("1920×1080 → 2560×1440", plan.resolutionText)
        assertEquals("mpv 기본 확대", plan.supportingText)
        assertEquals("끄기", plan.shaderLabel)
    }

    private fun List<UpscaleStep>.sizes(): List<Pair<Int, Int>> = map { it.width to it.height }
}
