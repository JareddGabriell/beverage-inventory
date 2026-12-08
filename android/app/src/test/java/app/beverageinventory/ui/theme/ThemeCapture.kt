package app.beverageinventory.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.test.junit4.ComposeContentTestRule

/**
 * Renders [BeverageInventoryTheme] and returns the color scheme its content
 * sees, so the tests check what the app shows and not a copy of Color.kt.
 * setContent runs once per test, so each test captures one scheme.
 */
fun ComposeContentTestRule.captureColorScheme(darkTheme: Boolean): ColorScheme {
    lateinit var scheme: ColorScheme
    setContent {
        BeverageInventoryTheme(darkTheme = darkTheme) {
            scheme = MaterialTheme.colorScheme
        }
    }
    waitForIdle()
    return scheme
}

/** Like [captureColorScheme], for the typography of the theme. */
fun ComposeContentTestRule.captureTypography(): Typography {
    lateinit var typography: Typography
    setContent {
        BeverageInventoryTheme(darkTheme = false) {
            typography = MaterialTheme.typography
        }
    }
    waitForIdle()
    return typography
}
