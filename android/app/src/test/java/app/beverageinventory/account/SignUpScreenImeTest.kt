package app.beverageinventory.account

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.Invite
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isLessThanOrEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The keyboard (IME) does not cover the main action of the longest forms, as
 * LoginScreenImeTest checks for the login. The other account screens share
 * its FormColumn.
 */
@RunWith(AndroidJUnit4::class)
class SignUpScreenImeTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theKeyboardDoesNotCoverTheMainActionOfTheManagerSignUp() = assertMainActionAboveTheKeyboard { modifier ->
        SignUpScreen(
            state = SignUpUiState(),
            onInstallCodeChange = {},
            onEmailChange = {},
            onUsernameChange = {},
            onPasswordChange = {},
            onSubmit = {},
            onBack = {},
            modifier = modifier,
        )
    }

    @Test
    fun theKeyboardDoesNotCoverTheMainActionOfTheStaffSignUp() = assertMainActionAboveTheKeyboard { modifier ->
        InviteScreen(
            state = InviteUiState(invite = Invite.NewStaff),
            onCodeChange = {},
            onEmailChange = {},
            onUsernameChange = {},
            onPasswordChange = {},
            onSubmit = {},
            onBackToCode = {},
            onBack = {},
            modifier = modifier,
        )
    }

    private fun assertMainActionAboveTheKeyboard(screen: @Composable (Modifier) -> Unit) {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding -> screen(Modifier.padding(padding)) }
            }
        }
        val rootHeight = compose.onRoot().getBoundsInRoot().bottom
        // Half the screen, enough to cover the action of an unpadded screen.
        val keyboardHeight = rootHeight * 0.5f

        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            val pixels = (keyboardHeight.value * decor.resources.displayMetrics.density).toInt()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, pixels))
                .setVisible(WindowInsetsCompat.Type.ime(), true)
                .build()
            ViewCompat.dispatchApplyWindowInsets(decor, insets)
        }

        val button = compose.onNodeWithText("Continuar").performScrollTo().getBoundsInRoot()
        assertThat(button.bottom.value).isLessThanOrEqualTo((rootHeight - keyboardHeight + 1.dp).value)
    }
}
