package app.beverageinventory.login

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** The login screen in light and dark, and with an error (Roborazzi, approved images in src/test/screenshots). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LoginScreenScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun loginScreen() = capture(darkTheme = false, LoginUiState())

    @Test
    fun loginScreenDark() = capture(darkTheme = true, LoginUiState())

    @Test
    fun loginScreenWithError() =
        capture(darkTheme = false, LoginUiState(username = "ana", password = "x", error = LoginError.WrongCredentials))

    private fun capture(darkTheme: Boolean, state: LoginUiState) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    LoginScreen(
                        state = state,
                        onUsernameChange = {},
                        onPasswordChange = {},
                        onSubmit = {},
                        onForgotPassword = {},
                        onCreateManagerAccount = {},
                        onHaveInvite = {},
                        modifier = Modifier.padding(padding),
                    )
                }
            }
        }

        compose.onRoot().captureRoboImage()
    }
}
