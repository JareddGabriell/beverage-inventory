package app.beverageinventory.account

import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SignUpStartRequest
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** The account step of the manager sign-up. */
class SignUpViewModelTest : AccountTestBase() {

    @Test
    fun theMainActionNeedsEveryFieldAndAValidPassword() {
        val full = SignUpUiState(installCode = "ABCD", email = "ana@example.com", username = "ana", password = password)

        assertThat(full.canSubmit).isTrue()
        listOf(
            full.copy(installCode = " "),
            full.copy(email = " "),
            full.copy(username = " "),
            full.copy(password = password.take(7)),
            full.copy(submitting = true),
        ).forEach { assertThat(it.canSubmit, "canSubmit without a field").isFalse() }
    }

    @Test
    fun anIncompleteFormCallsNoServer() = runTest {
        SignUpViewModel(accounts()).onSubmit()

        assertThat(api.signUpStarts).isEmpty()
    }

    @Test
    fun aSentCodeMovesOnToTheCode() = runTest {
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

            val request = api.signUpStarts.single()
            assertThat(request)
                .isEqualTo(SignUpStartRequest(request.id, "ABCD", "ana@example.com", "ana", password))
            assertThat(UUID.fromString(request.id)).isNotNull()
            // The typed values stay: the manager can come back and ask for another code.
            assertThat(awaitItem()).isEqualTo(typed.copy(sentCode = SentSignUpCode(request.id, "ana@example.com")))
        }
    }

    @Test
    fun comingBackDoesNotOpenTheCodeAgain() = runTest {
        api.start = { SessionFakes.noContent() }
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        assertThat(viewModel.uiState.value.sentCode).isNotNull()

        viewModel.onCodeScreenOpened()

        assertThat(viewModel.uiState.value.sentCode).isNull()
    }

    @Test
    fun anotherCodeIsForTheSameManager() = runTest {
        api.start = { SessionFakes.noContent() }
        val viewModel = filledViewModel()

        viewModel.onSubmit()
        viewModel.onCodeScreenOpened()
        viewModel.onSubmit()

        assertThat(api.signUpStarts.map { it.id }.distinct().size).isEqualTo(1)
        assertThat(api.signUpStarts.size).isEqualTo(2)
    }

    @Test
    fun eachRefusalShowsItsError() = runTest {
        assertThat(errorAfter { SessionFakes.refusal(403) }).isEqualTo(AccountError.WrongInstallCode)
        assertThat(errorAfter { SessionFakes.refusal(409) }).isEqualTo(AccountError.SignUpClosed)
        assertThat(errorAfter { SessionFakes.refusal(429) }).isEqualTo(AccountError.Locked(null))
        assertThat(errorAfter { SessionFakes.refusal(400) }).isEqualTo(AccountError.InvalidData)
        assertThat(errorAfter { SessionFakes.refusal(500) }).isEqualTo(AccountError.Failed)
        assertThat(errorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
    }

    @Test
    fun aNewAttemptClearsTheError() = runTest {
        api.start = { SessionFakes.refusal(403) }
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        assertThat(viewModel.uiState.value.error).isNotNull()
        api.start = { SessionFakes.noContent() }

        viewModel.onSubmit()

        assertThat(viewModel.uiState.value.error).isNull()
    }

    @Test
    fun theStateLeavesTheTypedValuesOutOfItsText() {
        val text = SignUpUiState("ABCD", "ana@example.com", "anas", password, sentCode = SentSignUpCode("1", "ana@example.com"))
            .toString()

        assertThat(listOf("ABCD", "ana@example.com", "anas", password).filter { it in text }).isEmpty()
    }

    /** A password manager saves what the form showed once the account exists. */
    @Test
    fun theFormCannotChangeWhileItIsSent() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.start = {
            answered.await()
            SessionFakes.refusal(403)
        }
        val viewModel = filledViewModel()
        val typed = viewModel.uiState.value
        viewModel.onSubmit()

        viewModel.onInstallCodeChange("EFGH")
        viewModel.onEmailChange("bia@example.com")
        viewModel.onUsernameChange("bia")
        viewModel.onPasswordChange(SessionFakes.secret())
        answered.complete(Unit)

        val state = viewModel.uiState.value
        assertThat(state).isEqualTo(typed.copy(error = state.error))
    }

    private suspend fun TestScope.errorAfter(start: suspend () -> retrofit2.Response<Unit>): AccountError? {
        api.start = start
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.sentCode).isNull()
        return state.error
    }

    private fun TestScope.filledViewModel() = SignUpViewModel(accounts()).apply {
        onInstallCodeChange("ABCD")
        onEmailChange(" ana@example.com ")
        onUsernameChange("ana")
        onPasswordChange(password)
    }
}
