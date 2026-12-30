package app.beverageinventory.login

import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.LoginRequest
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The login screen state, with a fake server and a real DataStore file (fake cipher). */
class LoginViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    private val api = FakeAuthApi()

    @Test
    fun theMainActionNeedsAUsernameAndAPassword() = runTest {
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value.canSubmit).isFalse()

        viewModel.onUsernameChange("ana")
        assertThat(viewModel.uiState.value.canSubmit).isFalse()

        viewModel.onPasswordChange(SessionFakes.secret())
        assertThat(viewModel.uiState.value.canSubmit).isTrue()

        viewModel.onUsernameChange(" ")
        assertThat(viewModel.uiState.value.canSubmit).isFalse()
    }

    @Test
    fun submittingWithoutCredentialsCallsNoServer() = runTest {
        val viewModel = viewModel()

        viewModel.onSubmit()

        assertThat(api.requests).isEqualTo(emptyList())
    }

    @Test
    fun aSuccessfulLoginStoresTheSession() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.answer = {
            answered.await()
            SessionFakes.tokenResponse()
        }
        val repository = repository()
        val viewModel = LoginViewModel(repository)
        val password = SessionFakes.secret()
        viewModel.onUsernameChange("ana")
        viewModel.onPasswordChange(password)

        viewModel.uiState.test {
            assertThat(awaitItem().submitting).isFalse()
            viewModel.onSubmit()
            val submitting = awaitItem()
            assertThat(submitting.submitting).isTrue()
            assertThat(submitting.canSubmit).isFalse()
            answered.complete(Unit)
            // The password does not stay in memory once it served.
            assertThat(awaitItem()).isEqualTo(LoginUiState(username = "ana"))
        }
        assertThat(api.requests).containsExactly(LoginRequest("ana", password))
        assertThat(repository.session.first()).isNotNull()
    }

    @Test
    fun wrongCredentialsShowTheirError() = runTest {
        api.answer = { throw SessionFakes.httpError(401) }

        assertThat(errorAfterSubmit()).isEqualTo(LoginError.WrongCredentials)
    }

    @Test
    fun aLockShowsTheMinutesToWait() = runTest {
        api.answer = { throw SessionFakes.httpError(429, retryAfter = "900") }

        assertThat(errorAfterSubmit()).isEqualTo(LoginError.Locked(minutes = 15))
    }

    @Test
    fun aLockRoundsThePartialMinuteUp() = runTest {
        api.answer = { throw SessionFakes.httpError(429, retryAfter = "61") }

        assertThat(errorAfterSubmit()).isEqualTo(LoginError.Locked(minutes = 2))
    }

    @Test
    fun aLockWithoutRetryAfterShowsNoMinutes() = runTest {
        api.answer = { throw SessionFakes.httpError(429) }

        assertThat(errorAfterSubmit()).isEqualTo(LoginError.Locked(minutes = null))
    }

    @Test
    fun noConnectionOnTheFirstLoginShowsItsError() = runTest {
        api.answer = { throw IOException("offline") }

        assertThat(errorAfterSubmit()).isEqualTo(LoginError.NoConnection)
    }

    @Test
    fun anyOtherFailureShowsTheGenericError() = runTest {
        api.answer = { throw SessionFakes.httpError(503) }

        assertThat(errorAfterSubmit()).isEqualTo(LoginError.Failed)
    }

    @Test
    fun aNewAttemptClearsThePreviousError() = runTest {
        api.answer = { throw SessionFakes.httpError(401) }
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        api.answer = { SessionFakes.tokenResponse() }

        viewModel.onSubmit()

        assertThat(viewModel.uiState.value.error).isEqualTo(null)
    }

    @Test
    fun theStateLeavesThePasswordOutOfItsText() {
        val password = SessionFakes.secret()

        assertThat(LoginUiState(username = "ana", password = password).toString().contains(password)).isFalse()
    }

    /** A password manager saves what the form shows once the login succeeds. */
    @Test
    fun theFormCannotChangeWhileItIsSent() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.answer = {
            answered.await()
            throw SessionFakes.httpError(401)
        }
        val viewModel = filledViewModel()
        val typed = viewModel.uiState.value
        viewModel.onSubmit()

        viewModel.onUsernameChange("bia")
        viewModel.onPasswordChange(SessionFakes.secret())
        answered.complete(Unit)

        assertThat(viewModel.uiState.value).isEqualTo(typed.copy(error = LoginError.WrongCredentials))
    }

    private fun TestScope.errorAfterSubmit(): LoginError? {
        val viewModel = filledViewModel()
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        return state.error
    }

    private fun TestScope.filledViewModel() = viewModel().apply {
        onUsernameChange("ana")
        onPasswordChange(SessionFakes.secret())
    }

    private fun TestScope.viewModel() = LoginViewModel(repository())

    private fun TestScope.repository() =
        SessionRepository(api, SessionFakes.store(folder.root.resolve("session.pb"), backgroundScope), SessionFakes.clock)
}
