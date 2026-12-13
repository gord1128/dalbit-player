package app.dalbit.player.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Neutral night scheme: the chrome stays colorless so the video is the only color on screen.
 * The moonlight accent ([primary]) marks only selection and "current" state.
 */
val DalbitDarkColorScheme = darkColorScheme(
    primary = Color(0xFFE8D7A0),
    onPrimary = Color(0xFF1A1814),
    primaryContainer = Color(0xFF34312A),
    onPrimaryContainer = Color(0xFFE8D7A0),
    secondary = Color(0xFFC8C8CC),
    onSecondary = Color(0xFF161618),
    secondaryContainer = Color(0xFF2C2C31),
    onSecondaryContainer = Color(0xFFE6E6E8),
    tertiary = Color(0xFFC8C8CC),
    onTertiary = Color(0xFF161618),
    background = Color(0xFF161618),
    onBackground = Color(0xFFE6E6E8),
    surface = Color(0xFF161618),
    onSurface = Color(0xFFE6E6E8),
    surfaceVariant = Color(0xFF232327),
    onSurfaceVariant = Color(0xFFA2A2A8),
    surfaceContainerLowest = Color(0xFF101012),
    surfaceContainerLow = Color(0xFF1C1C1F),
    surfaceContainer = Color(0xFF232327),
    surfaceContainerHigh = Color(0xFF2A2A2F),
    surfaceContainerHighest = Color(0xFF3A3A40),
    inverseSurface = Color(0xFFE4E4E7),
    inverseOnSurface = Color(0xFF161618),
    outline = Color(0xFF7C7C82),
    outlineVariant = Color(0xFF2A2A2E),
    scrim = Color(0xFF000000),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** Tokens M3's [androidx.compose.material3.ColorScheme] has no slot for, mostly for overlays above video. */
@Immutable
data class DalbitExtendedColors(
    /** Floating control panel above video; no blur is possible over the mpv SurfaceView. */
    val glassCapsule: Color,
    /** Small floating chips above video (skip, unlock, HUD, errors). */
    val glassChip: Color,
    /** Playback settings panel; opaque so the video does not smear behind text. */
    val glassDrawer: Color,
    val glassBorder: Color,
    /** Brighter edge for floating buttons that must read as tappable over any frame. */
    val glassBorderStrong: Color,
    val glassDivider: Color,
    val glassFillSubtle: Color,
    val glassFill: Color,
    val glassFillActive: Color,
    val scrubberTrack: Color,
    val scrubberBuffer: Color,
    val scrubberMarker: Color,
    val onGlassPrimary: Color,
    val onGlassSecondary: Color,
    val onGlassDisabled: Color,
    /** List row separators on the library surfaces. */
    val listDivider: Color,
    /** Third text level (captions, column headers). */
    val textTertiary: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val DarkDalbitExtendedColors = DalbitExtendedColors(
    glassCapsule = Color(0xDB1C1C1F),
    glassChip = Color(0xDB1C1C1F),
    glassDrawer = Color(0xFF1C1C1F),
    glassBorder = Color(0x12FFFFFF),
    glassBorderStrong = Color(0x47FFFFFF),
    glassDivider = Color(0x14FFFFFF),
    glassFillSubtle = Color(0x1AFFFFFF),
    glassFill = Color(0x24FFFFFF),
    glassFillActive = Color(0x24E8D7A0),
    scrubberTrack = Color(0x33FFFFFF),
    scrubberBuffer = Color(0x52FFFFFF),
    scrubberMarker = Color(0x73FFFFFF),
    onGlassPrimary = Color(0xFFFFFFFF),
    onGlassSecondary = Color(0xFFC9C9CE),
    onGlassDisabled = Color(0x5CFFFFFF),
    listDivider = Color(0xFF222225),
    // Smallest neutral that clears WCAG AA 4.5:1 on surfaceContainer (#232327): 4.50:1.
    textTertiary = Color(0xFF89898F),
    warningContainer = Color(0x1AFFB4AB),
    onWarningContainer = Color(0xFFFFB4AB),
)
