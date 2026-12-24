package app.beverageinventory.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The login screen on Robolectric: its texts, its errors and its actions. */
@RunWith(AndroidJUnit4::class)
class LoginScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun showsTheFieldsTheMainActionAndBothEntries() {
        show(LoginUiState())

        listOf("Estoque Pantanal", "Usuário", "Senha", "Entrar", "Esqueci minha senha", "Criar conta de gerente", "Tenho um convite")
            .forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun typingGoesUpAsEvents() {
        // The screen is controlled: it shows what the state says, so the test
        // feeds the typed text back, as the ViewModel does.
        var state by mutableStateOf(LoginUiState())
        compose.setContent {
            BeverageInventoryTheme {
                LoginScreen(
                    state = state,
                    onUsernameChange = { events += "username:$it"; state = state.copy(username = it) },
                    onPasswordChange = { events += "password:$it"; state = state.copy(password = it) },
                    onSubmit = {},
                    onForgotPassword = {},
                    onCreateManagerAccount = {},
                    onHaveInvite = {},
                )
            }
        }

        compose.onNodeWithText("Usuário").performTextInput("ana")
        compose.onNodeWithText("Senha").performTextInput("x")

        compose.runOnIdle { assertThat(events).containsExactly("username:ana", "password:x") }
    }

    @Test
    fun thePasswordIsHidden() {
        show(LoginUiState(password = "x"))

        compose.onNodeWithText("Senha").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
    }

    @Test
    fun theMainActionIsOffUntilBothFieldsAreFilled() {
        show(LoginUiState(username = "ana"))

        compose.onNodeWithText("Entrar").assertIsNotEnabled()
    }

    @Test
    fun theMainActionIsOffWhileSigningIn() {
        show(LoginUiState(username = "ana", password = "x", submitting = true))

        compose.onNodeWithText("Entrar").assertIsNotEnabled()
    }

    @Test
    fun theMainActionSubmits() {
        show(LoginUiState(username = "ana", password = "x"))

        compose.onNodeWithText("Entrar").performScrollTo().assertIsEnabled().performClick()

        assertThat(events).containsExactly("submit")
    }

    @Test
    fun theKeyboardActionOfThePasswordSubmits() {
        show(LoginUiState(username = "ana", password = "x"))

        compose.onNodeWithText("Senha").performImeAction()

        // The field sends the password it holds before submitting.
        assertThat(events).containsExactly("password:x", "submit")
    }

    @Test
    fun theKeyboardActionSendsTheLastTypedPasswordBeforeSubmitting() {
        // The state has not caught up with the typed password yet.
        show(LoginUiState(username = "ana"))

        compose.onNodeWithText("Senha").performTextInput("x")
        compose.onNodeWithText("Senha").performImeAction()

        compose.runOnIdle {
            assertThat(events.indexOf("password:x")).isEqualTo(0)
            assertThat(events.last()).isEqualTo("submit")
        }
    }

    @Test
    fun theEntriesOpenTheResetTheSignUpAndTheInvite() {
        show(LoginUiState())

        compose.onNodeWithText("Esqueci minha senha").performScrollTo().performClick()
        compose.onNodeWithText("Criar conta de gerente").performScrollTo().performClick()
        compose.onNodeWithText("Tenho um convite").performScrollTo().performClick()

        assertThat(events).containsExactly("forgotPassword", "createManagerAccount", "haveInvite")
    }

    @Test
    fun wrongCredentials() = assertErrorShown(LoginError.WrongCredentials, "Usuário ou senha incorretos.")

    @Test
    fun lockedForMinutes() =
        assertErrorShown(LoginError.Locked(minutes = 15), "Muitas tentativas. Tente de novo em 15 minutos.")

    @Test
    fun lockedForOneMinute() =
        assertErrorShown(LoginError.Locked(minutes = 1), "Muitas tentativas. Tente de novo em 1 minuto.")

    @Test
    fun lockedWithoutAKnownTime() =
        assertErrorShown(LoginError.Locked(minutes = null), "Muitas tentativas. Tente de novo mais tarde.")

    @Test
    fun noConnectionOnTheFirstLogin() = assertErrorShown(
        LoginError.NoConnection,
        "Sem conexão. O primeiro acesso neste aparelho precisa de internet.",
    )

    @Test
    fun anyOtherFailure() = assertErrorShown(LoginError.Failed, "Não foi possível entrar. Tente de novo.")

    @Test
    fun aNewStateReplacesTheError() {
        var state by mutableStateOf(LoginUiState(error = LoginError.WrongCredentials))
        compose.setContent { BeverageInventoryTheme { screen(state) } }

        compose.runOnIdle { state = LoginUiState() }

        compose.onNodeWithText("Usuário ou senha incorretos.").assertDoesNotExist()
    }

    private fun assertErrorShown(error: LoginError, text: String) {
        show(LoginUiState(username = "ana", password = "x", error = error))

        compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        assertThat(events).isEqualTo(emptyList())
    }

    private fun show(state: LoginUiState) = compose.setContent { BeverageInventoryTheme { screen(state) } }

    @androidx.compose.runtime.Composable
    private fun screen(state: LoginUiState) = LoginScreen(
        state = state,
        onUsernameChange = { events += "username:$it" },
        onPasswordChange = { events += "password:$it" },
        onSubmit = { events += "submit" },
        onForgotPassword = { events += "forgotPassword" },
        onCreateManagerAccount = { events += "createManagerAccount" },
        onHaveInvite = { events += "haveInvite" },
    )
}
