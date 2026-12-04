package app.beverageinventory

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Visual regression layer: Roborazzi on Robolectric. The approved image is in
 * src/test/screenshots; ./gradlew test fails when the rendering differs from it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartScreenScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun startScreen() {
        // A fixed light theme without dynamic color, so the image does not
        // depend on the wallpaper or the system theme.
        compose.setContent {
            BeverageInventoryTheme(darkTheme = false, dynamicColor = false) {
                StartScreen()
            }
        }

        compose.onRoot().captureRoboImage()
    }
}
