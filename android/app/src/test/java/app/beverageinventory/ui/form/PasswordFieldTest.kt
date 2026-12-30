package app.beverageinventory.ui.form

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PasswordFieldTest {

    @get:Rule
    val compose = createComposeRule()

    /**
     * While a request is sent, the password on the screen is the one it
     * carries: a password manager saves the text of the field, not the
     * password the server accepted.
     */
    @Test
    fun aLockedFieldKeepsItsText() {
        var locked by mutableStateOf(true)
        val sent = mutableListOf<String>()
        compose.setContent {
            BeverageInventoryTheme {
                PasswordField(
                    password = "x",
                    onPasswordChange = { sent += it },
                    label = "Senha",
                    onSubmit = {},
                    contentType = ContentType.Password,
                    locked = locked,
                )
            }
        }

        compose.onNodeWithText("Senha").performTextInput("y")
        compose.runOnIdle { locked = false }
        compose.onNodeWithText("Senha").performImeAction()

        compose.runOnIdle { assertThat(sent).containsExactly("x") }
    }
}
