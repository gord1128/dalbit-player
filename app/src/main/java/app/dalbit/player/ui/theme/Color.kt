package app.dalbit.player.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Pure Cinema Darkroom scheme: neutral near-black surfaces keep the chrome quiet behind real
 * Liquid Glass refraction, while restrained Moonlight Ivory marks active state.
 */
val DalbitDarkColorScheme = darkColorScheme(
    primary = Color(0xFFEFE3C8),
    onPrimary = Color(0xFF121215),
    primaryContainer = Color(0xFF26262B),
    onPrimaryContainer = Color(0xFFF4F4F6),
    secondary = Color(0xFFC6C6CE),
    onSecondary = Color(0xFF0C0C0E),
    secondaryContainer = Color(0xFF242429),
    onSecondaryContainer = Color(0xFFF4F4F6),
    tertiary = Color(0xFFEFE3C8),
    onTertiary = Color(0xFF121215),
    tertiaryContainer = Color(0xFF26262B),
    onTertiaryContainer = Color(0xFFEFE3C8),
    background = Color(0xFF0C0C0E),
    onBackground = Color(0xFFF4F4F6),
    surface = Color(0xFF0C0C0E),
    onSurface = Color(0xFFF4F4F6),
    surfaceVariant = Color(0xFF1A1A1E),
    onSurfaceVariant = Color(0xFFA8A8B2),
    surfaceContainerLowest = Color(0xFF08080A),
    surfaceContainerLow = Color(0xFF131316),
    surfaceContainer = Color(0xFF1A1A1E),
    surfaceContainerHigh = Color(0xFF222227),
    surfaceContainerHighest = Color(0xFF2C2C32),
    inverseSurface = Color(0xFFF2F2F4),
    inverseOnSurface = Color(0xFF0C0C0E),
    outline = Color(0xFF6E6E78),
    outlineVariant = Color(0xFF242429),
    scrim = Color(0xFF000000),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/**
 * Pure Cinema Daylight scheme: cool neutral paper surfaces keep frosted Liquid Glass crisp,
 * while Deep Moonlight Bronze keeps >= 4.5:1 contrast on light containers.
 */
val DalbitLightColorScheme = lightColorScheme(
    primary = Color(0xFF7A5D24),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFFFFF),
    onPrimaryContainer = Color(0xFF141417),
    secondary = Color(0xFF4A4A54),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E5EC),
    onSecondaryContainer = Color(0xFF141417),
    tertiary = Color(0xFF7A5D24),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF3EBDC),
    onTertiaryContainer = Color(0xFF3E2D0D),
    background = Color(0xFFF4F4F7),
    onBackground = Color(0xFF141417),
    surface = Color(0xFFF4F4F7),
    onSurface = Color(0xFF141417),
    surfaceVariant = Color(0xFFE6E6EC),
    onSurfaceVariant = Color(0xFF55555F),
    surfaceContainerLowest = Color(0xFFE4E4EB),
    surfaceContainerLow = Color(0xFFFAFAFC),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFECECF2),
    surfaceContainerHighest = Color(0xFFDDDDE5),
    inverseSurface = Color(0xFF1C1C21),
    inverseOnSurface = Color(0xFFF8F8FA),
    outline = Color(0xFF787885),
    outlineVariant = Color(0xFFE0E0E8),
    scrim = Color(0xFF000000),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

/** Tokens M3's [androidx.compose.material3.ColorScheme] has no slot for, mostly for overlays above video. */
@Immutable
data class DalbitExtendedColors(
    val isDark: Boolean,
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
    val sidebarSelectionFill: Color,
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
    val overlayChip: Color,
    val overlayBadge: Color,
    val videoProgressActive: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
)

val DarkDalbitExtendedColors = DalbitExtendedColors(
    isDark = true,
    glassCapsule = Color(0xD9151518),
    glassChip = Color(0xD9151518),
    glassDrawer = Color(0xFF131316),
    glassBorder = Color(0x14FFFFFF),
    glassBorderStrong = Color(0x47FFFFFF),
    glassDivider = Color(0x14FFFFFF),
    glassFillSubtle = Color(0x1AFFFFFF),
    glassFill = Color(0x24FFFFFF),
    glassFillActive = Color(0x1FEFE3C8),
    sidebarSelectionFill = Color(0x17FFFFFF),
    scrubberTrack = Color(0x33FFFFFF),
    scrubberBuffer = Color(0x52FFFFFF),
    scrubberMarker = Color(0x73FFFFFF),
    onGlassPrimary = Color(0xFFFFFFFF),
    onGlassSecondary = Color(0xFFC9C9CE),
    onGlassDisabled = Color(0x5CFFFFFF),
    listDivider = Color(0xFF1D1D22),
    // Smallest neutral that clears WCAG AA 4.5:1 on surfaceContainer (#1A1A1E).
    textTertiary = Color(0xFF8E8E98),
    overlayChip = Color(0x9E0C0C0E),
    overlayBadge = Color(0xBA0C0C0E),
    videoProgressActive = Color(0xFFEFE3C8),
    warningContainer = Color(0x1AFFB4AB),
    onWarningContainer = Color(0xFFFFB4AB),
)

val LightDalbitExtendedColors = DalbitExtendedColors(
    isDark = false,
    // Video overlay tokens stay dark so playback controls never wash out bright frames.
    glassCapsule = Color(0xD9151518),
    glassChip = Color(0xD9151518),
    glassDrawer = Color(0xFF131316),
    glassBorder = Color(0x18000000),
    glassBorderStrong = Color(0x47FFFFFF),
    glassDivider = Color(0x14000000),
    glassFillSubtle = Color(0x0D000000),
    glassFill = Color(0x14000000),
    glassFillActive = Color(0x1A7A5D24),
    sidebarSelectionFill = Color(0x12000000),
    scrubberTrack = Color(0x33FFFFFF),
    scrubberBuffer = Color(0x52FFFFFF),
    scrubberMarker = Color(0x73FFFFFF),
    onGlassPrimary = Color(0xFFFFFFFF),
    onGlassSecondary = Color(0xFFC9C9CE),
    onGlassDisabled = Color(0x5CFFFFFF),
    listDivider = Color(0xFFE4E4EA),
    textTertiary = Color(0xFF666672),
    overlayChip = Color(0x9E0C0C0E),
    overlayBadge = Color(0xBA0C0C0E),
    videoProgressActive = Color(0xFFEFE3C8),
    warningContainer = Color(0x1AB3261E),
    onWarningContainer = Color(0xFFB3261E),
)
