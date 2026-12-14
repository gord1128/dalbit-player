package app.dalbit.player.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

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

@Composable
fun DalbitTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDalbitColors provides DarkDalbitExtendedColors) {
        MaterialTheme(
            colorScheme = DalbitDarkColorScheme,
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
