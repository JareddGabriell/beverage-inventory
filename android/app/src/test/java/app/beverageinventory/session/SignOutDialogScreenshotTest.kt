package app.beverageinventory.session

import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The sign-out warning in light and dark (Roborazzi, approved images in src/test/screenshots). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class SignOutDialogScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun signOutWarning() = capture(darkTheme = false)

    @Test
    fun signOutWarningDark() = capture(darkTheme = true)

    private fun capture(darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) {
                SignOutDialog(pending = 3, onConfirm = {}, onDismiss = {})
            }
        }

        compose.onNode(isDialog()).captureRoboImage()
    }
}
