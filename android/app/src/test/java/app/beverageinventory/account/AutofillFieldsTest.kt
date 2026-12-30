package app.beverageinventory.account

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.autofill.FillableData
import androidx.compose.ui.autofill.createFromText
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.Invite
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.login.LoginScreen
import app.beverageinventory.login.LoginUiState
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What each field before the login says it is to a password manager (#137):
 * an existing login on the login screen, a new one where an account or a
 * password is created, and nothing of a login for the codes.
 */
@RunWith(AndroidJUnit4::class)
class AutofillFieldsTest {

    @get:Rule
    val compose = createComposeRule()

    private val password = SessionFakes.secret()

    @Test
    fun theLoginAsksForAnExistingLogin() {
        show { Login(LoginUiState()) }

        assertField("Usuário", ContentType.Username)
        assertField("Senha", ContentType.Password)
    }

    /** What a password manager does when the person picks a saved login. */
    @Test
    fun aSavedLoginFillsBothFieldsAndTheButtonWorksWithoutTyping() {
        var state by mutableStateOf(LoginUiState())
        var submitted: LoginUiState? = null
        show {
            Login(
                state,
                onUsernameChange = { state = state.copy(username = it) },
                onPasswordChange = { state = state.copy(password = it) },
                onSubmit = { submitted = state },
            )
        }

        fill("Usuário", "ana")
        fill("Senha", password)
        compose.onNodeWithText("Entrar").performScrollTo().assertIsEnabled().performClick()

        assertThat(submitted).isEqualTo(LoginUiState(username = "ana", password = password))
    }

    @Test
    fun theManagerSignUpCreatesALogin() {
        show {
            SignUpScreen(
                state = SignUpUiState(),
                onInstallCodeChange = {},
                onEmailChange = {},
                onUsernameChange = {},
                onPasswordChange = {},
                onSubmit = {},
                onBack = {},
            )
        }

        assertNotForAutofill("Código de instalação")
        assertField("E-mail", ContentType.EmailAddress)
        assertField("Usuário", ContentType.NewUsername)
        assertField("Senha", ContentType.NewPassword)
    }

    @Test
    fun theInviteCodeIsNotForAutofill() {
        show { InviteForm(InviteUiState()) }

        assertNotForAutofill("Código do convite")
    }

    @Test
    fun theStaffSignUpCreatesALogin() {
        show { InviteForm(InviteUiState(invite = Invite.NewStaff)) }

        assertField("E-mail", ContentType.EmailAddress)
        assertField("Usuário", ContentType.NewUsername)
        assertField("Senha", ContentType.NewPassword)
    }

    @Test
    fun aResetInviteCreatesAPassword() {
        show { InviteForm(InviteUiState(invite = Invite.Reset("ana"))) }

        assertField("Nova senha", ContentType.NewPassword)
    }

    @Test
    fun thePasswordResetByEmailCreatesAPassword() {
        show {
            PasswordResetCodeScreen(
                state = PasswordResetCodeUiState(),
                email = "ana@example.com",
                onCodeChange = {},
                onNewPasswordChange = {},
                onSubmit = {},
                onAnotherCode = {},
                onBackToLogin = {},
            )
        }

        assertEmailCode()
        assertField("Nova senha", ContentType.NewPassword)
    }

    @Test
    fun theAddressOfAPasswordResetIsAnEmail() {
        show { PasswordResetScreen(PasswordResetUiState(), onEmailChange = {}, onSubmit = {}, onBack = {}) }

        assertField("E-mail", ContentType.EmailAddress)
    }

    @Test
    fun theCodeOfASignUpIsAnEmailCode() {
        show {
            SignUpCodeScreen(
                state = SignUpCodeUiState(),
                email = "ana@example.com",
                onCodeChange = {},
                onSubmit = {},
                onAnotherCode = {},
                onBackToLogin = {},
            )
        }

        assertEmailCode()
    }

    /** Not a login, but still a field with a type: SavedLoginFlowTest shows why it needs one. */
    private fun assertEmailCode() {
        val type = configOf("Código").getOrNull(SemanticsProperties.ContentType)
        assertThat(type).isNotNull()
        val logins = listOf(
            ContentType.Username, ContentType.NewUsername, ContentType.EmailAddress, ContentType.Password,
            ContentType.NewPassword,
        )
        assertThat(logins.find { it == type }).isNull()
    }

    /** The type must be on the node that autofill fills, or the password manager ignores it. */
    private fun assertField(label: String, type: ContentType) {
        val config = configOf(label)
        assertThat(config.getOrNull(SemanticsProperties.ContentType)).isEqualTo(type)
        assertThat(config.getOrNull(SemanticsActions.OnFillData)).isNotNull()
    }

    private fun assertNotForAutofill(label: String) {
        val config = configOf(label)
        assertThat(config.getOrNull(SemanticsProperties.ContentDataType)).isEqualTo(ContentDataType.None)
        assertThat(config.getOrNull(SemanticsProperties.ContentType)).isNull()
    }

    private fun fill(label: String, text: String) {
        val fill = configOf(label)[SemanticsActions.OnFillData].action!!
        compose.runOnUiThread { fill(FillableData.createFromText(text)!!) }
        compose.waitForIdle()
    }

    private fun configOf(label: String): SemanticsConfiguration =
        compose.onNodeWithText(label).fetchSemanticsNode().config

    private fun show(content: @Composable () -> Unit) = compose.setContent { BeverageInventoryTheme { content() } }

    @Composable
    private fun Login(
        state: LoginUiState,
        onUsernameChange: (String) -> Unit = {},
        onPasswordChange: (String) -> Unit = {},
        onSubmit: () -> Unit = {},
    ) = LoginScreen(
        state = state,
        onUsernameChange = onUsernameChange,
        onPasswordChange = onPasswordChange,
        onSubmit = onSubmit,
        onForgotPassword = {},
        onCreateManagerAccount = {},
        onHaveInvite = {},
    )

    @Composable
    private fun InviteForm(state: InviteUiState) = InviteScreen(
        state = state,
        onCodeChange = {},
        onEmailChange = {},
        onUsernameChange = {},
        onPasswordChange = {},
        onSubmit = {},
        onBackToCode = {},
        onBack = {},
    )
}
