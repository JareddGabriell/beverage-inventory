package app.beverageinventory.data.session

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response

/** The manager sign-up and the password reset against a fake server, with a real DataStore file. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val api = FakeAuthApi()
    private val password = SessionFakes.secret()
    private val manager = NewManager("id-1", SessionFakes.NAME, "ana@example.com", "ana", password)

    @Test
    fun aSignUpStartSendsTheAccount() = runTest {
        api.start = { SessionFakes.noContent() }

        assertThat(accounts().startSignUp(manager, "ABCD-EFGH")).isNull()

        assertThat(api.signUpStarts).containsExactly(
            SignUpStartRequest("id-1", "ABCD-EFGH", SessionFakes.NAME, "ana@example.com", "ana", password),
        )
    }

    @Test
    fun everyFieldButThePasswordIsSentWithoutSurroundingSpaces() = runTest {
        api.start = { SessionFakes.noContent() }
        val typed = NewManager("id-1", " Ana ", " ana@example.com ", " ana ", " $password ")

        accounts().startSignUp(typed, " ABCD ")
        accounts().startPasswordReset(" ana@example.com ")

        assertThat(api.signUpStarts).containsExactly(
            SignUpStartRequest("id-1", "ABCD", "Ana", "ana@example.com", "ana", " $password "),
        )
        assertThat(api.resetStarts).containsExactly(PasswordResetStartRequest("ana@example.com"))
    }

    @Test
    fun theRefusalsOfASignUpStart() = runTest {
        assertThat(signUpStartError(403)).isEqualTo(AccountError.WrongInstallCode)
        assertThat(signUpStartError(409)).isEqualTo(AccountError.SignUpClosed)
        assertThat(signUpStartError(429, "900")).isEqualTo(AccountError.Locked(Duration.ofMinutes(15)))
        assertThat(signUpStartError(429)).isEqualTo(AccountError.Locked(null))
        assertThat(signUpStartError(400)).isEqualTo(AccountError.InvalidData)
        assertThat(signUpStartError(500)).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aSignUpConfirmationSignsTheManagerIn() = runTest {
        val response = SessionFakes.tokenResponse(role = "manager")
        api.confirm = { response }
        val sessions = sessions()

        assertThat(AccountRepository(api, sessions).confirmSignUp("id-1", "012345")).isNull()

        assertThat(api.signUpConfirms).containsExactly(SignUpConfirmRequest("id-1", "012345"))
        assertThat(sessions.session.first()?.accessToken).isEqualTo(response.accessToken)
    }

    @Test
    fun theRefusalsOfASignUpConfirmation() = runTest {
        assertThat(signUpConfirmError(400)).isEqualTo(AccountError.WrongCode)
        assertThat(signUpConfirmError(410)).isEqualTo(AccountError.ExpiredCode)
        assertThat(signUpConfirmError(429)).isEqualTo(AccountError.CodeLocked)
        assertThat(signUpConfirmError(409)).isEqualTo(AccountError.SignUpClosed)
        assertThat(signUpConfirmError(500)).isEqualTo(AccountError.Failed)
    }

    @Test
    fun theRefusalsOfAPasswordResetStart() = runTest {
        api.start = { SessionFakes.refusal(400) }
        assertThat(accounts().startPasswordReset("ana")).isEqualTo(AccountError.InvalidData)

        api.start = { SessionFakes.refusal(500) }
        assertThat(accounts().startPasswordReset("ana@example.com")).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aPasswordResetConfirmationSignsTheManagerIn() = runTest {
        val response = SessionFakes.tokenResponse(role = "manager")
        api.confirm = { response }
        val sessions = sessions()

        assertThat(AccountRepository(api, sessions).confirmPasswordReset("ana@example.com", "012345", password)).isNull()

        assertThat(api.resetConfirms).containsExactly(PasswordResetConfirmRequest("ana@example.com", "012345", password))
        assertThat(sessions.session.first()?.accessToken).isEqualTo(response.accessToken)
    }

    /** The server answers every refused reset code alike, so the app cannot say more. */
    @Test
    fun aRefusedPasswordResetCode() = runTest {
        api.confirm = { throw SessionFakes.httpError(400) }

        assertThat(accounts().confirmPasswordReset("ana@example.com", "012345", password))
            .isEqualTo(AccountError.RefusedResetCode)
    }

    @Test
    fun anUnreachableServerIsNoConnectionInEveryStep() = runTest {
        api.start = { throw IOException("offline") }
        api.confirm = { throw IOException("offline") }

        assertThat(everyStep()).containsExactly(*Array(4) { AccountError.NoConnection })
    }

    /** A captive portal answers 200 with its own page: no code was sent. */
    @Test
    fun anAnswerThatIsNotTheServersFailsInEveryStep() = runTest {
        api.start = { Response.success(200, Unit) }
        api.confirm = { throw SerializationException("not JSON") }

        assertThat(everyStep()).containsExactly(*Array(4) { AccountError.Failed })
    }

    @Test
    fun aSessionThatCannotBeStoredFails() = runTest {
        api.confirm = { SessionFakes.tokenResponse() }
        val sessions = SessionRepository(api, UnreadableStore(), SessionFakes.clock)

        assertThat(AccountRepository(api, sessions).confirmSignUp("id-1", "012345")).isEqualTo(AccountError.Failed)
    }

    /** The server already created the session, so leaving the screen must not lose it. */
    @Test
    fun aConfirmationSurvivesLeavingTheScreen() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.confirm = {
            answered.await()
            SessionFakes.tokenResponse()
        }
        val steps = listOf<suspend (AccountRepository) -> AccountError?>(
            { it.confirmSignUp("id-1", "012345") },
            { it.confirmPasswordReset("ana@example.com", "012345", password) },
        )
        val stored = steps.map { step ->
            val sessions = sessions()
            val screen = launch { step(AccountRepository(api, sessions)) }
            runCurrent()
            screen.cancel()
            screen to sessions
        }

        answered.complete(Unit)

        stored.forEach { (screen, sessions) ->
            screen.join()
            assertThat(sessions.session.first()).isNotNull()
        }
    }

    private suspend fun TestScope.everyStep(): List<AccountError?> {
        val accounts = accounts()
        return listOf(
            accounts.startSignUp(manager, "ABCD"),
            accounts.confirmSignUp("id-1", "012345"),
            accounts.startPasswordReset("ana@example.com"),
            accounts.confirmPasswordReset("ana@example.com", "012345", password),
        )
    }

    private suspend fun TestScope.signUpStartError(status: Int, retryAfter: String? = null): AccountError? {
        api.start = { SessionFakes.refusal(status, retryAfter) }
        return accounts().startSignUp(manager, "ABCD")
    }

    private suspend fun TestScope.signUpConfirmError(status: Int): AccountError? {
        api.confirm = { throw SessionFakes.httpError(status) }
        return accounts().confirmSignUp("id-1", "012345")
    }

    private fun TestScope.accounts() = AccountRepository(api, sessions())

    // A file per repository: DataStore allows one active store on a file.
    private fun TestScope.sessions() =
        SessionRepository(api, SessionFakes.store(folder.newFolder().resolve("session.pb"), backgroundScope), SessionFakes.clock)
}
