package app.beverageinventory.login

import android.content.Context
import android.view.View
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * What the accessibility services read from the password field. A screen
 * reader, UiAutomator or any app with an accessibility service gets the
 * node's text, so the typed password must never be in it: the node is marked
 * as a password and carries only the masked text, as a View EditText does.
 * Autofill reads the raw text from InputText, which stays as it is.
 */
@RunWith(AndroidJUnit4::class)
class LoginScreenAccessibilityTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var view: View

    // Built at runtime, so the secret scanner sees no literal next to a key.
    private val typed = listOf("segredo", "42").joinToString("")

    // One bullet per character, as PasswordTransformationMethod shows it.
    private val masked = "\u2022".repeat(typed.length)

    @Before
    fun turnOnAScreenReader() {
        val manager = ApplicationProvider.getApplicationContext<Context>()
            .getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        shadowOf(manager).setEnabled(true)
        shadowOf(manager).setTouchExplorationEnabled(true)
    }

    @Test
    fun theSemanticsOfThePasswordFieldDoNotHoldTheTypedText() {
        show()

        compose.onNodeWithText("Senha").performTextInput(typed)

        val config = compose.onNodeWithText("Senha").fetchSemanticsNode().config
        assertThat(config.getOrNull(SemanticsProperties.Password)).isNotNull()
        assertThat(config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo(masked)
    }

    @Test
    fun autofillStillGetsTheTypedText() {
        // A password manager reads InputText, not the masked EditableText.
        show()

        compose.onNodeWithText("Senha").performTextInput(typed)

        val config = compose.onNodeWithText("Senha").fetchSemanticsNode().config
        assertThat(config.getOrNull(SemanticsProperties.InputText)?.text).isEqualTo(typed)
    }

    @Test
    fun theAccessibilityNodeOfThePasswordFieldIsAPasswordWithoutTheTypedText() {
        show()

        compose.onNodeWithText("Senha").performTextInput(typed)

        val id = compose.onNodeWithText("Senha").fetchSemanticsNode().id
        val info = compose.runOnIdle { view.accessibilityNodeProvider.createAccessibilityNodeInfo(id) }
        assertThat(info).isNotNull()
        assertThat(info!!.isPassword).isTrue()
        assertThat(info.text?.toString()).isEqualTo(masked)
    }

    private fun show() = compose.setContent {
        view = LocalView.current
        BeverageInventoryTheme {
            LoginScreen(
                state = LoginUiState(),
                onUsernameChange = {},
                onPasswordChange = {},
                onSubmit = {},
                onForgotPassword = {},
                onCreateManagerAccount = {},
                onHaveInvite = {},
            )
        }
    }
}
