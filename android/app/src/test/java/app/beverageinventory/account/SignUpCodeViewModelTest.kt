package app.beverageinventory.account

import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SignUpConfirmRequest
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

/** The email code step of a sign-up, the manager's or a staff member's. */
class SignUpCodeViewModelTest : AccountTestBase() {

    @Test
    fun theMainActionNeedsAWholeCode() {
        assertThat(SignUpCodeUiState(code = "01234").canSubmit).isFalse()
        assertThat(SignUpCodeUiState(code = "012345").canSubmit).isTrue()
        assertThat(SignUpCodeUiState(code = "012345", submitting = true).canSubmit).isFalse()
    }

    @Test
    fun aPastedCodeKeepsItsDigits() = runTest {
        val viewModel = viewModel()

        viewModel.onCodeChange(" 012 345 ")

        assertThat(viewModel.uiState.value.code).isEqualTo("012345")
    }

    @Test
    fun anIncompleteCodeCallsNoServer() = runTest {
        val viewModel = viewModel()
        viewModel.onCodeChange("0123")

        viewModel.onSubmit()

        assertThat(api.signUpConfirms).isEmpty()
    }

    @Test
    fun theRightCodeSignsTheManagerIn() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.confirm = {
            answered.await()
            SessionFakes.tokenResponse(role = "manager")
        }
        val sessions = sessions()
        val viewModel = SignUpCodeViewModel("id-1", SignUpAccount.Manager, AccountRepository(api, sessions))
        viewModel.onCodeChange("012345")

        viewModel.uiState.test {
            assertThat(awaitItem().submitting).isFalse()
            viewModel.onSubmit()
            assertThat(awaitItem()).isEqualTo(SignUpCodeUiState(code = "012345", submitting = true))
            answered.complete(Unit)
            // A used code cannot be sent again while the app root leaves this screen.
            assertThat(awaitItem()).isEqualTo(SignUpCodeUiState())
        }
        assertThat(api.signUpConfirms).containsExactly(SignUpConfirmRequest("id-1", "012345"))
        assertThat(sessions.session.first()).isNotNull()
    }

    @Test
    fun eachRefusalShowsItsError() = runTest {
        assertThat(errorAfter { throw SessionFakes.httpError(400) }).isEqualTo(AccountError.WrongCode)
        assertThat(errorAfter { throw SessionFakes.httpError(410) }).isEqualTo(AccountError.ExpiredCode)
        assertThat(errorAfter { throw SessionFakes.httpError(429) }).isEqualTo(AccountError.CodeLocked)
        assertThat(errorAfter { throw SessionFakes.httpError(409) }).isEqualTo(AccountError.SignUpClosed)
        assertThat(errorAfter { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
        assertThat(errorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
    }

    @Test
    fun theCodeOfAStaffMemberConfirmsTheStaffSignUp() = runTest {
        api.confirm = { SessionFakes.tokenResponse(role = "staff") }
        val viewModel = viewModel(SignUpAccount.Staff)
        viewModel.onCodeChange("012345")

        viewModel.onSubmit()

        // The session is written on a real thread.
        assertThat(viewModel.uiState.first { !it.submitting }).isEqualTo(SignUpCodeUiState())
        assertThat(api.staffSignUpConfirms).containsExactly(SignUpConfirmRequest("id-1", "012345"))
        assertThat(api.signUpConfirms).isEmpty()
    }

    @Test
    fun aNewAttemptClearsTheError() = runTest {
        val viewModel = viewModel()
        viewModel.onCodeChange("012345")
        api.confirm = { throw SessionFakes.httpError(400) }
        viewModel.onSubmit()
        assertThat(viewModel.uiState.value.error).isNotNull()
        api.confirm = { SessionFakes.tokenResponse() }

        viewModel.onSubmit()

        assertThat(viewModel.uiState.value.error).isNull()
    }

    @Test
    fun theStateLeavesTheCodeOutOfItsText() {
        assertThat("012345" in SignUpCodeUiState(code = "012345").toString()).isFalse()
    }

    private fun TestScope.errorAfter(confirm: suspend () -> TokenResponse): AccountError? {
        api.confirm = confirm
        val viewModel = viewModel()
        viewModel.onCodeChange("012345")
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.code).isEqualTo("012345")
        return state.error
    }

    private fun TestScope.viewModel(account: SignUpAccount = SignUpAccount.Manager) =
        SignUpCodeViewModel("id-1", account, accounts())
}
