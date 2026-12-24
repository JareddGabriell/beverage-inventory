package app.beverageinventory.account

import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.PasswordResetStartRequest
import app.beverageinventory.data.session.SessionFakes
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
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test
import retrofit2.Response

/** The email step of the manager's password reset. */
class PasswordResetViewModelTest : AccountTestBase() {

    @Test
    fun theMainActionNeedsAnEmail() {
        assertThat(PasswordResetUiState(email = " ").canSubmit).isFalse()
        assertThat(PasswordResetUiState(email = "ana@example.com").canSubmit).isTrue()
        assertThat(PasswordResetUiState(email = "ana@example.com", submitting = true).canSubmit).isFalse()
    }

    @Test
    fun anEmptyEmailCallsNoServer() = runTest {
        PasswordResetViewModel(accounts()).onSubmit()

        assertThat(api.resetStarts).isEmpty()
    }

    @Test
    fun aSentCodeMovesOnToTheCodeAndComingBackDoesNot() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.start = {
            answered.await()
            SessionFakes.noContent()
        }
        val viewModel = filledViewModel()

        viewModel.uiState.test {
            val typed = awaitItem()
            viewModel.onSubmit()
            assertThat(awaitItem()).isEqualTo(typed.copy(submitting = true))
            answered.complete(Unit)
            assertThat(awaitItem()).isEqualTo(typed.copy(codeSentTo = "ana@example.com"))

            viewModel.onCodeScreenOpened()
            assertThat(awaitItem()).isEqualTo(typed)
        }
        assertThat(api.resetStarts).containsExactly(PasswordResetStartRequest("ana@example.com"))
    }

    @Test
    fun eachRefusalShowsItsError() = runTest {
        assertThat(errorAfter { SessionFakes.refusal(400) }).isEqualTo(AccountError.InvalidData)
        assertThat(errorAfter { SessionFakes.refusal(500) }).isEqualTo(AccountError.Failed)
        assertThat(errorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
    }

    @Test
    fun aNewAttemptClearsTheError() = runTest {
        api.start = { SessionFakes.refusal(400) }
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        assertThat(viewModel.uiState.value.error).isNotNull()
        api.start = { SessionFakes.noContent() }

        viewModel.onSubmit()

        assertThat(viewModel.uiState.value.error).isNull()
    }

    @Test
    fun theStateLeavesTheEmailOutOfItsText() {
        val state = PasswordResetUiState(email = "ana@example.com", codeSentTo = "ana@example.com")

        assertThat("ana@example.com" in state.toString()).isFalse()
    }

    private fun TestScope.errorAfter(start: suspend () -> Response<Unit>): AccountError? {
        api.start = start
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.codeSentTo).isNull()
        return state.error
    }

    private fun TestScope.filledViewModel() =
        PasswordResetViewModel(accounts()).apply { onEmailChange(" ana@example.com ") }
}
