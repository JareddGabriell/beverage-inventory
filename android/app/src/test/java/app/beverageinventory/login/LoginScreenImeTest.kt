package app.beverageinventory.login

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isLessThanOrEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The keyboard (IME) does not cover the main action. Robolectric shows no
 * keyboard, so the test dispatches IME insets to the window, as the system
 * does when the keyboard opens, on an edge-to-edge activity as MainActivity is.
 */
@RunWith(AndroidJUnit4::class)
class LoginScreenImeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theKeyboardDoesNotCoverTheMainAction() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                // As in BeverageInventoryApp: the Scaffold pads for the system bars only.
                Scaffold(modifier = Modifier.fillMaxSize()) { padding ->
                    LoginScreen(
                        state = LoginUiState(username = "ana", password = "x"),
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
        val rootHeight = compose.onRoot().getBoundsInRoot().bottom
        val keyboardHeight = rootHeight * KEYBOARD_SHARE

        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            val pixels = (keyboardHeight.value * decor.resources.displayMetrics.density).toInt()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, pixels))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(decor, insets)
        }

        val button = compose.onNodeWithText("Entrar").performScrollTo().getBoundsInRoot()
        assertThat(button.bottom.value).isLessThanOrEqualTo((rootHeight - keyboardHeight).value + TOLERANCE.value)
    }

    private companion object {
        /** The keyboard takes half the screen, enough to cover the action of an unpadded screen. */
        const val KEYBOARD_SHARE = 0.5f
        val TOLERANCE = 1.dp
    }
}
