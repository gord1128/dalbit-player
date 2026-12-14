package app.dalbit.player.ui

import app.dalbit.player.playback.AppThemeMode
import app.dalbit.player.playback.PlaybackLibrary
import app.dalbit.player.playback.PlayerPreferences
import app.dalbit.player.playback.RecentMedia
import app.dalbit.player.ui.theme.resolveDarkTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class ThemeModeTest {

    @Test
    fun `resolveDarkTheme follows mode on library screens and always forces dark on player screen`() {
        assertTrue(resolveDarkTheme(AppThemeMode.System, systemDark = true, onPlayerScreen = false))
        assertFalse(resolveDarkTheme(AppThemeMode.System, systemDark = false, onPlayerScreen = false))
        assertTrue(resolveDarkTheme(AppThemeMode.Dark, systemDark = false, onPlayerScreen = false))
        assertFalse(resolveDarkTheme(AppThemeMode.Light, systemDark = true, onPlayerScreen = false))

        // Playback screens stay dark even when the user picks Light or the system is in day mode.
        assertTrue(resolveDarkTheme(AppThemeMode.System, systemDark = false, onPlayerScreen = true))
        assertTrue(resolveDarkTheme(AppThemeMode.Dark, systemDark = false, onPlayerScreen = true))
        assertTrue(resolveDarkTheme(AppThemeMode.Light, systemDark = false, onPlayerScreen = true))
    }

    @Test
    fun `PlayerPreferences defaults to System and persists Light Dark System`() {
        val prefs = PlayerPreferences(RuntimeEnvironment.getApplication())
        assertEquals(AppThemeMode.System, prefs.themeMode)

        prefs.themeMode = AppThemeMode.Light
        assertEquals(AppThemeMode.Light, prefs.themeMode)

        prefs.themeMode = AppThemeMode.Dark
        assertEquals(AppThemeMode.Dark, prefs.themeMode)

        prefs.themeMode = AppThemeMode.System
        assertEquals(AppThemeMode.System, prefs.themeMode)
    }

    @Test
    fun `PlaybackLibrary remove and restore keeps metadata and thumbnail intact`() {
        val library = PlaybackLibrary(RuntimeEnvironment.getApplication())
        val entry = RecentMedia(
            key = "undo-k1",
            uri = "smb://nas/mono/S01E01.mkv",
            name = "S01E01.mkv",
            positionSeconds = 120.0,
            durationSeconds = 1400.0,
            completed = false,
            thumbnailPath = "/cache/thumb.webp",
            updatedAt = 100L,
        )
        library.save(entry)
        assertEquals(listOf(entry), library.recent().filter { it.key == "undo-k1" })

        library.remove("undo-k1")
        assertTrue(library.recent().none { it.key == "undo-k1" })

        library.restore("undo-k1")
        assertEquals(entry, library.recent().firstOrNull { it.key == "undo-k1" })
    }
}
