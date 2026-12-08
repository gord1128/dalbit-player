package app.dalbit.player.ui

import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.ui.components.InspectorTab
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class QuickInspectorDrawerTest {

    @Test
    fun testTabEnumValues() {
        assertEquals("비디오", InspectorTab.Video.title)
        assertEquals("오디오", InspectorTab.Audio.title)
        assertEquals("자막", InspectorTab.Subtitles.title)
        assertEquals("정보", InspectorTab.Info.title)
    }

    @Test
    fun testShaderPresetSelection() {
        var selectedPreset = ShaderPreset.None
        val onSelect = { preset: ShaderPreset -> selectedPreset = preset }
        onSelect(ShaderPreset.FSR)
        assertEquals(ShaderPreset.FSR, selectedPreset)
    }
}
