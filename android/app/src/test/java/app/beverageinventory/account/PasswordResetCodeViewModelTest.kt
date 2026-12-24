package app.beverageinventory.account

import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.PasswordResetConfirmRequest
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.TokenResponse
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The code and new password step of the manager's password reset. */
class PasswordResetCodeViewModelTest : AccountTestBase() {

    @Test
    fun theMainActionNeedsAWholeCodeAndAValidPassword() {
        val full = PasswordResetCodeUiState(code = "012345", newPassword = password)

        assertThat(full.canSubmit).isTrue()
        assertThat(full.copy(code = "01234").canSubmit).isFalse()
        assertThat(full.copy(newPassword = password.take(7)).canSubmit).isFalse()
        assertThat(full.copy(submitting = true).canSubmit).isFalse()
    }

    @Test
    fun aPastedCodeKeepsItsDigits() = runTest {
        val viewModel = PasswordResetCodeViewModel("ana@example.com", accounts())

        viewModel.onCodeChange(" 012 345 ")

        assertThat(viewModel.uiState.value.code).isEqualTo("012345")
    }

    @Test
    fun anIncompleteFormCallsNoServer() = runTest {
        PasswordResetCodeViewModel("ana@example.com", accounts()).onSubmit()

        assertThat(api.resetConfirms).isEmpty()
    }

    @Test
    fun theRightCodeSetsThePasswordAndSignsTheManagerIn() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.confirm = {
            answered.await()
            SessionFakes.tokenResponse(role = "manager")
        }
        val sessions = sessions()
        val viewModel = filled(PasswordResetCodeViewModel("ana@example.com", AccountRepository(api, sessions)))

        viewModel.uiState.test {
            val typed = awaitItem()
            viewModel.onSubmit()
            assertThat(awaitItem()).isEqualTo(typed.copy(submitting = true))
            answered.complete(Unit)
            // Neither the code nor the password stays in memory once it served.
            assertThat(awaitItem()).isEqualTo(PasswordResetCodeUiState())
        }
        assertThat(api.resetConfirms).containsExactly(PasswordResetConfirmRequest("ana@example.com", "012345", password))
        assertThat(sessions.session.first()).isNotNull()
    }

    @Test
    fun eachRefusalShowsItsError() = runTest {
        assertThat(errorAfter { throw SessionFakes.httpError(400) }).isEqualTo(AccountError.RefusedResetCode)
        assertThat(errorAfter { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
        assertThat(errorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
    }

    @Test
    fun aNewAttemptClearsTheError() = runTest {
        api.confirm = { throw SessionFakes.httpError(400) }
        val viewModel = filled(PasswordResetCodeViewModel("ana@example.com", accounts()))
        viewModel.onSubmit()
        assertThat(viewModel.uiState.value.error).isNotNull()
        api.confirm = { SessionFakes.tokenResponse() }

        viewModel.onSubmit()

        assertThat(viewModel.uiState.value.error).isNull()
    }

    @Test
    fun theStateLeavesTheCodeAndThePasswordOutOfItsText() {
        val text = PasswordResetCodeUiState(code = "012345", newPassword = password).toString()

        assertThat("012345" in text || password in text).isFalse()
    }

    private fun TestScope.errorAfter(confirm: suspend () -> TokenResponse): AccountError? {
        api.confirm = confirm
        val viewModel = filled(PasswordResetCodeViewModel("ana@example.com", accounts()))
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.newPassword).isEqualTo(password)
        return state.error
    }

    private fun filled(viewModel: PasswordResetCodeViewModel) = viewModel.apply {
        onCodeChange("012345")
        onNewPasswordChange(password)
    }
}
