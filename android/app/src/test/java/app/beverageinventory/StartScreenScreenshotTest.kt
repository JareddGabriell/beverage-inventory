package app.beverageinventory

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.session.AppUiState
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * Visual regression layer: Roborazzi on Robolectric. The approved images are
 * in src/test/screenshots; ./gradlew test fails when the rendering differs
 * from them. Each test sets the scheme, so the images do not depend on the
 * system theme.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartScreenScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun startScreen() {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = false) {
                BeverageInventoryApp(AppUiState.SignedIn(SessionFakes.NAME))
            }
        }

        compose.onRoot().captureRoboImage()
    }

    @Test
    fun startScreenDark() {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = true) {
                BeverageInventoryApp(AppUiState.SignedIn(SessionFakes.NAME))
            }
        }

        compose.onRoot().captureRoboImage()
    }
}
