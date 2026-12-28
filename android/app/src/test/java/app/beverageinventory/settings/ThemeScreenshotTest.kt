package app.beverageinventory.settings

import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The theme setting with each mode in use (Roborazzi, #69). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class ThemeScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun system() = capture(ThemeMode.System, darkTheme = false)

    @Test
    fun systemDark() = capture(ThemeMode.System, darkTheme = true)

    @Test
    fun light() = capture(ThemeMode.Light, darkTheme = false)

    @Test
    fun dark() = capture(ThemeMode.Dark, darkTheme = true)

    private fun capture(mode: ThemeMode, darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) { Surface { ThemeScreen(ThemeUiState(mode), onSelect = {}) } }
        }
        compose.onRoot().captureRoboImage()
    }
}
