package app.beverageinventory.account

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.Invite
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The sign-up, password reset and invite screens in light and dark, and with an error
 * (Roborazzi, approved images in src/test/screenshots). The size is a common
 * phone's, so the image shows what a manager sees before scrolling.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class AccountScreensScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private val signUpCode = SignUpCodeUiState(code = "012345")

    // Invented code and user (security.md).
    private val inviteCode = InviteUiState(code = "ABCDEFGHIJKL")
    private val inviteNewStaff = inviteCode.copy(invite = Invite.NewStaff)
    private val inviteReset = inviteCode.copy(invite = Invite.Reset("ana"))

    @Test
    fun signUp() = capture(darkTheme = false) { SignUp(SignUpUiState(), it) }

    @Test
    fun signUpDark() = capture(darkTheme = true) { SignUp(SignUpUiState(), it) }

    @Test
    fun signUpClosed() = capture(darkTheme = false) {
        val typed = SignUpUiState(installCode = "ABCD", email = "ana@example.com", username = "ana")
        SignUp(typed.copy(error = AccountError.SignUpClosed), it)
    }

    @Test
    fun signUpCode() = capture(darkTheme = false) { SignUpCode(signUpCode, it) }

    @Test
    fun signUpCodeDark() = capture(darkTheme = true) { SignUpCode(signUpCode, it) }

    @Test
    fun signUpCodeExpired() = capture(darkTheme = false) {
        SignUpCode(signUpCode.copy(error = AccountError.ExpiredCode), it)
    }

    @Test
    fun passwordReset() = capture(darkTheme = false) { Reset(it) }

    @Test
    fun passwordResetDark() = capture(darkTheme = true) { Reset(it) }

    @Test
    fun passwordResetCode() = capture(darkTheme = false) { ResetCode(PasswordResetCodeUiState(), it) }

    @Test
    fun passwordResetCodeDark() = capture(darkTheme = true) { ResetCode(PasswordResetCodeUiState(), it) }

    @Test
    fun passwordResetCodeRefused() = capture(darkTheme = false) {
        ResetCode(PasswordResetCodeUiState(code = "012345", error = AccountError.RefusedResetCode), it)
    }

    @Test
    fun inviteCode() = capture(darkTheme = false) { InviteForm(inviteCode, it) }

    @Test
    fun inviteCodeDark() = capture(darkTheme = true) { InviteForm(inviteCode, it) }

    @Test
    fun inviteCodeRefused() = capture(darkTheme = false) {
        InviteForm(inviteCode.copy(error = AccountError.RefusedInviteCode), it)
    }

    @Test
    fun inviteNewStaff() = capture(darkTheme = false) { InviteForm(inviteNewStaff, it) }

    @Test
    fun inviteNewStaffDark() = capture(darkTheme = true) { InviteForm(inviteNewStaff, it) }

    @Test
    fun inviteNewStaffUsernameTaken() = capture(darkTheme = false) {
        InviteForm(
            inviteNewStaff.copy(email = "ana@example.com", username = "ana", error = AccountError.UsernameTaken),
            it,
        )
    }

    @Test
    fun inviteReset() = capture(darkTheme = false) { InviteForm(inviteReset, it) }

    @Test
    fun inviteResetDark() = capture(darkTheme = true) { InviteForm(inviteReset, it) }

    private fun capture(darkTheme: Boolean, screen: @Composable (Modifier) -> Unit) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) {
                Scaffold(modifier = Modifier.fillMaxSize()) { padding -> screen(Modifier.padding(padding)) }
            }
        }

        compose.onRoot().captureRoboImage()
    }

    @Composable
    private fun SignUp(state: SignUpUiState, modifier: Modifier) = SignUpScreen(
        state = state,
        onInstallCodeChange = {},
        onEmailChange = {},
        onUsernameChange = {},
        onPasswordChange = {},
        onSubmit = {},
        onBack = {},
        modifier = modifier,
    )

    @Composable
    private fun SignUpCode(state: SignUpCodeUiState, modifier: Modifier) = SignUpCodeScreen(
        state = state,
        email = "ana@example.com",
        onCodeChange = {},
        onSubmit = {},
        onAnotherCode = {},
        onBackToLogin = {},
        modifier = modifier,
    )

    @Composable
    private fun Reset(modifier: Modifier) = PasswordResetScreen(
        state = PasswordResetUiState(email = "ana@example.com"),
        onEmailChange = {},
        onSubmit = {},
        onBack = {},
        modifier = modifier,
    )

    @Composable
    private fun ResetCode(state: PasswordResetCodeUiState, modifier: Modifier) = PasswordResetCodeScreen(
        state = state,
        email = "ana@example.com",
        onCodeChange = {},
        onNewPasswordChange = {},
        onSubmit = {},
        onAnotherCode = {},
        onBackToLogin = {},
        modifier = modifier,
    )

    @Composable
    private fun InviteForm(state: InviteUiState, modifier: Modifier) = InviteScreen(
        state = state,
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
