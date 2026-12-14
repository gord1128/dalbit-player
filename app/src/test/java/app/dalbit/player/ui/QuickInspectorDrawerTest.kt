package app.dalbit.player.ui

import app.dalbit.player.playback.ShaderPreset
import app.dalbit.player.ui.components.InspectorTab
import app.dalbit.player.ui.components.formatMediaLocation
import app.dalbit.player.ui.components.speedLabel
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

    @Test
    fun speedLabelsAlwaysCarryTheMultiplier() {
        assertEquals("0.75×", speedLabel(0.75))
        assertEquals("1.0×", speedLabel(1.0))
        assertEquals("1.25×", speedLabel(1.25))
        assertEquals("1.5×", speedLabel(1.5))
        assertEquals("2.0×", speedLabel(2.0))
    }

    @Test
    fun mediaLocationPrefersTheRegisteredServerName() {
        assertEquals(
            "명건 나스 · storage/video",
            formatMediaLocation("smb://100.88.200.128/storage/video/S01E02.mkv", null) { host ->
                if (host == "100.88.200.128") "명건 나스" else null
            },
        )
    }

    @Test
    fun mediaLocationFallsBackToHostAndLocalDevice() {
        assertEquals(
            "100.88.200.128 · storage",
            formatMediaLocation("smb://100.88.200.128/storage/a.mkv", null),
        )
        assertEquals("이 기기", formatMediaLocation("file:///sdcard/a.mkv", null))
    }
}
