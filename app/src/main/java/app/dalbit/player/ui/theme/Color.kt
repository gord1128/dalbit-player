package app.dalbit.player.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Phase Drift (dark): neutral near-black surfaces keep the chrome quiet behind real Liquid Glass
 * refraction, while Phase Indigo marks everything the user presses, toggles, or selects.
 * Moonlight Ivory is reserved for viewing traces (see [DalbitExtendedColors.videoProgressActive]).
 */
val DalbitDarkColorScheme = darkColorScheme(
    primary = Color(0xFF8EA0E6),
    onPrimary = Color(0xFF0C0C0E),
    primaryContainer = Color(0xFF222845),
    onPrimaryContainer = Color(0xFFE4E8FA),
    secondary = Color(0xFFC6C6CE),
    onSecondary = Color(0xFF0C0C0E),
    secondaryContainer = Color(0xFF242429),
    onSecondaryContainer = Color(0xFFF4F4F6),
    // Ivory is a viewing trace, not chrome: it stays available but nothing in the UI uses it.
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
 * Phase Drift (light): cool neutral paper surfaces keep frosted Liquid Glass crisp, while Phase
 * Indigo keeps >= 4.5:1 contrast on light containers. No bronze: the palette is achromatic plus
 * indigo, with ivory reserved for viewing traces only.
 */
val DalbitLightColorScheme = lightColorScheme(
    primary = Color(0xFF4258C2),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE8ECFA),
    onPrimaryContainer = Color(0xFF1D2A6B),
    secondary = Color(0xFF4A4A54),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE5E5EC),
    onSecondaryContainer = Color(0xFF141417),
    tertiary = Color(0xFFEFE3C8),
    onTertiary = Color(0xFF141417),
    tertiaryContainer = Color(0xFFF1ECDD),
    onTertiaryContainer = Color(0xFF3A342A),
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
    /** Segmented control track behind the selected chip. */
    val segmentedTrack: Color,
    /** Fill for the primary action button and the switch-on track. */
    val primaryAction: Color,
    val onPrimaryAction: Color,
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
    glassFillActive = Color(0x1F8EA0E6),
    segmentedTrack = Color(0xFF101014),
    primaryAction = Color(0xFF4B60C7),
    onPrimaryAction = Color(0xFFF4F5FA),
    sidebarSelectionFill = Color(0x296B80DC),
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
    glassFillActive = Color(0x1A4258C2),
    segmentedTrack = Color(0xFFE6E6EE),
    primaryAction = Color(0xFF4258C2),
    onPrimaryAction = Color(0xFFFFFFFF),
    sidebarSelectionFill = Color(0x1C4258C2),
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
