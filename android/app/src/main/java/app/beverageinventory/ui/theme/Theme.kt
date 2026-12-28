package app.beverageinventory.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable

/**
 * The app theme: the brand colors of docs/design/DESIGN.md, never the
 * wallpaper colors (dynamic color is off by decision), and Montserrat.
 * MainActivity gives the light or dark scheme from the theme setting (Sistema,
 * Claro, Escuro).
 */
@Composable
fun BeverageInventoryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        typography = Typography,
        content = content,
    )
}
