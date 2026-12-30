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
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.Invite
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.domain.AccountRules
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** "Tenho um convite" on Robolectric: the code step, the two kinds of second step, their errors and actions. */
@RunWith(AndroidJUnit4::class)
class InviteScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()
    private val password = SessionFakes.secret()
    private val fullCode = InviteUiState(code = CODE)
    private val fullNewStaff = fullCode.copy(invite = Invite.NewStaff, email = "ana@example.com", username = "ana", password = password)
    private val fullReset = fullCode.copy(invite = Invite.Reset("ana"), password = password)

    @Test
    fun theCodeStepShowsItsFieldAndActions() {
        show(InviteUiState())

        assertShown(
            "Tenho um convite", "Digite o código que o gerente compartilhou com você.", "Código do convite",
            "Continuar", "Voltar",
        )
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
    }

    /** The manager sees the code in groups of 4, so the staff member does too. */
    @Test
    fun theCodeIsShownInGroupsOf4() {
        var state by mutableStateOf(InviteUiState(code = "ABCDE"))
        show { InviteForm(state) }
        assertThat(shownCode()).isEqualTo("ABCD-E")

        compose.runOnIdle { state = fullCode }

        assertThat(shownCode()).isEqualTo("ABCD-EFGH-IJKL")
    }

    @Test
    fun typingTheCodeGoesUpAsEvents() {
        var state by mutableStateOf(InviteUiState())
        show { InviteForm(state, onCodeChange = { state = state.copy(code = AccountRules.inviteCodeOf(it)) }) }

        type("Código do convite", "abcd efgh ijkl")

        compose.runOnIdle { assertThat(state.code).isEqualTo(CODE) }
    }

    @Test
    fun theCodeStepActions() {
        show(fullCode)

        click("Continuar")
        click("Voltar")
        compose.onNodeWithText("Código do convite").performImeAction()

        assertThat(events).containsExactly("submit", "back", "submit")
    }

    @Test
    fun theCodeCannotBeEditedWhileItIsChecked() {
        show(fullCode.copy(submitting = true))

        compose.onNodeWithText("Código do convite").assertIsNotEnabled()
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
    }

    @Test
    fun theCodeStepErrors() = assertErrors(
        { InviteForm(fullCode.copy(error = it)) },
        AccountError.RefusedInviteCode to
            "Código incorreto, vencido, já usado ou com tentativas esgotadas. Peça um novo convite ao gerente " +
            "ou, se já usou este código, entre pelo login.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
        AccountError.Failed to "Algo deu errado. Tente de novo.",
    )

    @Test
    fun aNewStaffInviteAsksForTheAccount() {
        show(fullCode.copy(invite = Invite.NewStaff))

        assertShown("Criar sua conta", "E-mail", "Usuário", "Senha", "De 8 a 128 caracteres.", "Continuar", "Voltar")
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
        compose.onNodeWithText("Código do convite").assertDoesNotExist()
        compose.onNodeWithText("Nome").assertDoesNotExist()
    }

    @Test
    fun typingTheAccountGoesUpAsEvents() {
        var state by mutableStateOf(fullCode.copy(invite = Invite.NewStaff))
        show {
            InviteForm(
                state,
                onEmailChange = { state = state.copy(email = it) },
                onUsernameChange = { state = state.copy(username = it) },
                onPasswordChange = { state = state.copy(password = it) },
            )
        }

        type("E-mail", "ana@example.com")
        type("Usuário", "ana")
        type("Senha", password)

        compose.runOnIdle { assertThat(state).isEqualTo(fullNewStaff) }
    }

    @Test
    fun theNewStaffStepActions() {
        show(fullNewStaff)

        click("Continuar")
        click("Voltar")
        compose.onNodeWithText("Senha").performImeAction()

        assertThat(events).containsExactly("submit", "backToCode", "submit")
    }

    @Test
    fun theNewStaffStepErrors() = assertErrors(
        { InviteForm(fullNewStaff.copy(error = it)) },
        AccountError.UsernameTaken to "Este usuário já existe. Escolha outro.",
        AccountError.EmailTaken to
            "Este e-mail já está em outra conta. Use outro ou, se a conta é sua, entre pelo login.",
        AccountError.InviteEmailsUsedUp to
            "Este convite já enviou códigos demais. Peça um novo convite ao gerente.",
        AccountError.InvalidData to "Confira os dados: algum campo não é válido, como o e-mail.",
        AccountError.RefusedInviteCode to
            "Código incorreto, vencido, já usado ou com tentativas esgotadas. Peça um novo convite ao gerente " +
            "ou, se já usou este código, entre pelo login.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
    )

    /** The staff member forgot the password, and may have forgotten the username too: the screen says it. */
    @Test
    fun aResetInviteAsksForTheNewPasswordOfItsUser() {
        show(fullCode.copy(invite = Invite.Reset("ana")))

        assertShown(
            "Redefinir senha", "Escolha uma nova senha para o usuário ana.", "Nova senha", "De 8 a 128 caracteres.",
            "Trocar senha e entrar", "Voltar",
        )
        compose.onNodeWithText("Trocar senha e entrar").assertIsNotEnabled()
        compose.onNodeWithText("Nome").assertDoesNotExist()
    }

    @Test
    fun theResetStepActions() {
        show(fullReset)

        click("Trocar senha e entrar")
        click("Voltar")

        assertThat(events).containsExactly("submit", "backToCode")
    }

    @Test
    fun theResetStepErrors() = assertErrors(
        { InviteForm(fullReset.copy(error = it)) },
        AccountError.RefusedInviteCode to
            "Código incorreto, vencido, já usado ou com tentativas esgotadas. Peça um novo convite ao gerente " +
            "ou, se já usou este código, entre pelo login.",
        AccountError.NoConnection to "Sem conexão. Confira a internet e tente de novo.",
    )

    @Test
    fun accessibilityServicesNeverGetTheTypedPasswords() {
        var state by mutableStateOf(fullNewStaff)
        show { InviteForm(state) }
        assertMasked("Senha")

        compose.runOnIdle { state = fullReset }

        assertMasked("Nova senha")
    }

    private fun shownCode(): String? =
        compose.onNodeWithText("Código do convite").fetchSemanticsNode().config
            .getOrNull(SemanticsProperties.EditableText)?.text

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

    private fun show(state: InviteUiState) = show { InviteForm(state) }

    private fun show(content: @Composable () -> Unit) = compose.setContent { BeverageInventoryTheme { content() } }

    @Composable
    private fun InviteForm(
        state: InviteUiState,
        onCodeChange: (String) -> Unit = {},
        onEmailChange: (String) -> Unit = {},
        onUsernameChange: (String) -> Unit = {},
        onPasswordChange: (String) -> Unit = {},
    ) = InviteScreen(
        state = state,
        onCodeChange = onCodeChange,
        onEmailChange = onEmailChange,
        onUsernameChange = onUsernameChange,
        onPasswordChange = onPasswordChange,
        onSubmit = { events += "submit" },
        onBackToCode = { events += "backToCode" },
        onBack = { events += "back" },
    )

    private companion object {
        /** An invented invite code. */
        const val CODE = "ABCDEFGHIJKL"
    }
}
