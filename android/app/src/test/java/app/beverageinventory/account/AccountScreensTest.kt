package app.beverageinventory.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The sign-up and password reset screens on Robolectric: their texts, errors and actions. */
@RunWith(AndroidJUnit4::class)
class AccountScreensTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val password = SessionFakes.secret()
    private val fullSignUp = SignUpUiState("ABCD", "ana@example.com", "ana", password)
    private val fullResetCode = PasswordResetCodeUiState(code = "012345", newPassword = password)

    @Test
    fun theSignUpShowsItsFieldsAndActions() {
        show { SignUp(SignUpUiState()) }

        assertShown(
            "Criar conta de gerente", "Código de instalação", "Aparece no registro do servidor enquanto não há gerente.",
            "E-mail", "Usuário", "Senha", "De 8 a 128 caracteres.", "Continuar", "Voltar",
        )
        compose.onNodeWithText("Nome").assertDoesNotExist()
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
    }

    @Test
    fun typingInTheSignUpGoesUpAsEvents() {
        var state by mutableStateOf(SignUpUiState())
        show {
            SignUpScreen(
                state = state,
                onInstallCodeChange = { state = state.copy(installCode = it) },
                onEmailChange = { state = state.copy(email = it) },
                onUsernameChange = { state = state.copy(username = it) },
                onPasswordChange = { state = state.copy(password = it) },
                onSubmit = {},
                onBack = {},
            )
        }

        type("Código de instalação", "ABCD")
        type("E-mail", "ana@example.com")
        type("Usuário", "ana")
        type("Senha", password)

        compose.runOnIdle { assertThat(state).isEqualTo(fullSignUp) }
    }

    @Test
    fun theSignUpSubmitsAndGoesBack() {
        show { SignUp(fullSignUp) }

        click("Continuar")
        click("Voltar")

        assertThat(events).containsExactly("submit", "back")
    }

    @Test
    fun theSignUpErrors() = assertErrors(
        { SignUp(fullSignUp.copy(error = it)) },
        AccountError.WrongInstallCode to "Código de instalação incorreto.",
        AccountError.SignUpClosed to "Já existe um gerente cadastrado. Volte ao login e entre com o usuário e a senha dele.",
        AccountError.Locked(Duration.ofSeconds(61)) to "Muitas tentativas. Tente de novo em 2 minutos.",
        AccountError.Locked(Duration.ofSeconds(60)) to "Muitas tentativas. Tente de novo em 1 minuto.",
        AccountError.Locked(null) to "Muitas tentativas. Tente de novo mais tarde.",
        AccountError.InvalidData to "Confira os dados: algum campo não é válido, como o e-mail.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
        AccountError.Failed to "Algo deu errado. Tente de novo.",
    )

    @Test
    fun theSignUpCodeSaysWhereTheCodeWent() {
        show { SignUpCode(SignUpCodeUiState()) }

        assertShown(
            "Confira seu e-mail", "Enviamos um código de 6 dígitos para ana@example.com. Ele vale por 15 minutos.",
            "Código", "Criar conta", "Pedir outro código", "Voltar ao login",
        )
        compose.onNodeWithText("Criar conta").assertIsNotEnabled()
    }

    @Test
    fun theSignUpCodeActions() {
        show { SignUpCode(SignUpCodeUiState(code = "012345")) }

        click("Criar conta")
        click("Pedir outro código")
        click("Voltar ao login")
        compose.onNodeWithText("Código").performImeAction()

        assertThat(events).containsExactly("submit", "anotherCode", "backToLogin", "submit")
    }

    @Test
    fun theSignUpCodeErrors() = assertErrors(
        { SignUpCode(SignUpCodeUiState(code = "012345", error = it)) },
        AccountError.WrongCode to "Código incorreto.",
        AccountError.ExpiredCode to "Este código venceu ou foi trocado por outro. Peça outro código.",
        AccountError.CodeLocked to "Muitas tentativas com este código. Peça outro código.",
        AccountError.AccountTaken to
            "Outra conta acabou de usar este usuário ou e-mail. Toque em Pedir outro código para trocar.",
        AccountError.SignUpClosed to "Já existe um gerente cadastrado. Volte ao login e entre com o usuário e a senha dele.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
    )

    @Test
    fun thePasswordResetNamesTheInviteAsTheOtherWayAndShowsItsActions() {
        show { Reset(PasswordResetUiState(email = "ana@example.com")) }

        assertShown(
            "Redefinir senha",
            "Digite o e-mail da sua conta para receber um código. Se você é da equipe, também pode pedir um " +
                "convite ao gerente.",
            "E-mail",
        )
        click("Continuar")
        click("Voltar")
        compose.onNodeWithText("E-mail").performImeAction()
        assertThat(events).containsExactly("submit", "back", "submit")
    }

    @Test
    fun thePasswordResetErrors() = assertErrors(
        { Reset(PasswordResetUiState(email = "ana", error = it)) },
        AccountError.InvalidData to "Confira os dados: algum campo não é válido, como o e-mail.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
        AccountError.Failed to "Algo deu errado. Tente de novo.",
    )

    /** The app does not know whether the address is of an account, so it must not claim a code was sent. */
    @Test
    fun theResetCodeDoesNotSayWhetherTheAddressIsOfAnAccount() {
        show { ResetCode(PasswordResetCodeUiState()) }

        assertShown(
            "Confira seu e-mail",
            "Se ana@example.com for o e-mail de uma conta, ele vai receber um código de 6 dígitos, que vale por 15 minutos.",
            "Código", "Nova senha", "De 8 a 128 caracteres.", "Trocar senha e entrar", "Pedir outro código",
            "Voltar ao login",
        )
        compose.onNodeWithText("Trocar senha e entrar").assertIsNotEnabled()
    }

    @Test
    fun theResetCodeActions() {
        show { ResetCode(fullResetCode) }

        click("Trocar senha e entrar")
        click("Pedir outro código")
        click("Voltar ao login")

        assertThat(events).containsExactly("submit", "anotherCode", "backToLogin")
    }

    @Test
    fun theResetCodeErrors() = assertErrors(
        { ResetCode(fullResetCode.copy(error = it)) },
        AccountError.RefusedResetCode to
            "Código incorreto, vencido ou já usado. Peça outro código ou, se a senha já mudou, entre com ela no login.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
        AccountError.Failed to "Algo deu errado. Tente de novo.",
    )

    @Test
    @Config(qualifiers = "w800dp-h1280dp")
    fun theFormKeepsAReadableWidthOnATablet() {
        show { SignUp(fullSignUp) }

        compose.onNodeWithText("E-mail").assertWidthIsEqualTo(480.dp)
        compose.onNodeWithText("Continuar").assertWidthIsEqualTo(480.dp)
    }

    @Test
    fun accessibilityServicesNeverGetTheTypedPasswords() {
        var screen by mutableStateOf<@Composable () -> Unit>({ SignUp(fullSignUp) })
        show { screen() }
        assertMasked("Senha")

        compose.runOnIdle { screen = { ResetCode(fullResetCode) } }
        assertMasked("Nova senha")
    }

    private fun assertMasked(label: String) {
        val config = compose.onNodeWithText(label).fetchSemanticsNode().config
        assertThat(config.getOrNull(SemanticsProperties.EditableText)?.text).isEqualTo("\u2022".repeat(password.length))
    }

    private fun assertShown(vararg texts: String) =
        texts.forEach { compose.onNodeWithText(it).performScrollTo().assertIsDisplayed() }

    private fun assertErrors(screen: @Composable (AccountError?) -> Unit, vararg texts: Pair<AccountError, String>) {
        var error by mutableStateOf<AccountError?>(null)
        show { screen(error) }
        texts.forEach { (shown, text) ->
            compose.onNodeWithText(text).assertDoesNotExist()
            compose.runOnIdle { error = shown }
            compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
    }

    private fun type(label: String, text: String) =
        compose.onNodeWithText(label).performScrollTo().performTextInput(text)

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().assertIsEnabled().performClick()
    }

    private fun show(content: @Composable () -> Unit) = compose.setContent { BeverageInventoryTheme { content() } }

    @Composable
    private fun SignUp(state: SignUpUiState) = SignUpScreen(
        state = state,
        onInstallCodeChange = {},
        onEmailChange = {},
        onUsernameChange = {},
        onPasswordChange = {},
        onSubmit = { events += "submit" },
        onBack = { events += "back" },
    )

    @Composable
    private fun SignUpCode(state: SignUpCodeUiState) = SignUpCodeScreen(
        state = state,
        email = "ana@example.com",
        onCodeChange = {},
        onSubmit = { events += "submit" },
        onAnotherCode = { events += "anotherCode" },
        onBackToLogin = { events += "backToLogin" },
    )

    @Composable
    private fun Reset(state: PasswordResetUiState) = PasswordResetScreen(
        state = state,
        onEmailChange = {},
        onSubmit = { events += "submit" },
        onBack = { events += "back" },
    )

    @Composable
    private fun ResetCode(state: PasswordResetCodeUiState) = PasswordResetCodeScreen(
        state = state,
        email = "ana@example.com",
        onCodeChange = {},
        onNewPasswordChange = {},
        onSubmit = { events += "submit" },
        onAnotherCode = { events += "anotherCode" },
        onBackToLogin = { events += "backToLogin" },
    )
}
