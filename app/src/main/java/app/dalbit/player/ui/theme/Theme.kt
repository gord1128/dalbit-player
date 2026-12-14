package app.dalbit.player.ui.theme

import android.provider.Settings
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.dalbit.player.playback.AppThemeMode

val DalbitShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(18.dp),
)

/**
 * Defaulted so screens rendered without [DalbitTheme] (preview, isolated tests) still resolve
 * glass tokens instead of crashing.
 */
val LocalDalbitColors = staticCompositionLocalOf { DarkDalbitExtendedColors }
val LocalReduceMotion = staticCompositionLocalOf { false }

fun resolveDarkTheme(mode: AppThemeMode, systemDark: Boolean, onPlayerScreen: Boolean): Boolean =
    onPlayerScreen || when (mode) {
        AppThemeMode.System -> systemDark
        AppThemeMode.Dark -> true
        AppThemeMode.Light -> false
    }

@Composable
fun DalbitTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val reduceMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val extendedColors = if (darkTheme) DarkDalbitExtendedColors else LightDalbitExtendedColors
    val colorScheme = if (darkTheme) DalbitDarkColorScheme else DalbitLightColorScheme
    CompositionLocalProvider(
        LocalDalbitColors provides extendedColors,
        LocalReduceMotion provides reduceMotion,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DalbitTypography,
            shapes = DalbitShapes,
            content = content,
        )
    }
}

/** `DalbitTheme.colors.<token>` accessor for the glass/overlay extension tokens. */
object DalbitTheme {
    val colors: DalbitExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDalbitColors.current
}
