package app.beverageinventory.data.session

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Login against a fake server, and the stored session in a real DataStore file with a fake cipher. */
class SessionRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val api = FakeAuthApi()

    @Test
    fun aLoginStoresTheSessionWithTheUser() = runTest {
        val response = SessionFakes.tokenResponse()
        api.answer = { response }
        val repository = repository()
        val password = SessionFakes.secret()

        val result = repository.signIn("ana", password)

        assertThat(result).isEqualTo(SignInResult.SignedIn)
        assertThat(api.requests).containsExactly(LoginRequest("ana", password))
        assertThat(repository.session.first()).isEqualTo(
            Session(
                accessToken = response.accessToken,
                refreshToken = response.refreshToken,
                refreshExpiresAtEpochSecond = SessionFakes.NOW.epochSecond + SessionFakes.THIRTY_DAYS,
                userId = response.user.id,
                name = SessionFakes.NAME,
                role = "staff",
            ),
        )
    }

    @Test
    fun wrongCredentialsStoreNothing() = runTest {
        api.answer = { throw SessionFakes.httpError(401) }
        val repository = repository()

        assertThat(repository.signIn("ana", SessionFakes.secret())).isEqualTo(SignInResult.WrongCredentials)
        assertThat(repository.session.first()).isNull()
    }

    @Test
    fun aLockCarriesTheRetryAfterOfTheServer() = runTest {
        api.answer = { throw SessionFakes.httpError(429, retryAfter = "900") }

        val result = repository().signIn("ana", SessionFakes.secret())

        assertThat(result).isEqualTo(SignInResult.Locked(Duration.ofMinutes(15)))
    }

    @Test
    fun aLockWithoutRetryAfterHasNoDuration() = runTest {
        api.answer = { throw SessionFakes.httpError(429) }

        assertThat(repository().signIn("ana", SessionFakes.secret())).isEqualTo(SignInResult.Locked(null))
    }

    @Test
    fun anUnreachableServerIsNoConnection() = runTest {
        api.answer = { throw IOException("offline") }
        val repository = repository()

        assertThat(repository.signIn("ana", SessionFakes.secret())).isEqualTo(SignInResult.NoConnection)
        assertThat(repository.session.first()).isNull()
    }

    @Test
    fun anyOtherAnswerOfTheServerFails() = runTest {
        api.answer = { throw SessionFakes.httpError(500) }

        assertThat(repository().signIn("ana", SessionFakes.secret())).isEqualTo(SignInResult.Failed)
    }

    @Test
    fun aResponseThatDoesNotDecodeFails() = runTest {
        api.answer = { throw kotlinx.serialization.SerializationException("not JSON") }
        val repository = repository()

        assertThat(repository.signIn("ana", SessionFakes.secret())).isEqualTo(SignInResult.Failed)
        assertThat(repository.session.first()).isNull()
    }

    @Test
    fun aSessionTheKeystoreCannotEncryptFails() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val store = SessionFakes.store(file(), backgroundScope, FailingKeystoreCipher())

        assertThat(SessionRepository(api, store, SessionFakes.clock).signIn("ana", SessionFakes.secret()))
            .isEqualTo(SignInResult.Failed)
    }

    @Test
    fun aSessionThatCannotBeWrittenFails() = runTest {
        api.answer = { SessionFakes.tokenResponse() }

        assertThat(SessionRepository(api, UnreadableStore(), SessionFakes.clock).signIn("ana", SessionFakes.secret()))
            .isEqualTo(SignInResult.Failed)
    }

    @Test
    fun aSessionFileThatCannotBeReadIsNoSession() = runTest {
        assertThat(SessionRepository(api, UnreadableStore(), SessionFakes.clock).session.first()).isNull()
    }

    @Test
    fun theUsernameIsSentWithoutSurroundingSpaces() = runTest {
        api.answer = { SessionFakes.tokenResponse() }

        repository().signIn(" ana ", SessionFakes.secret())

        assertThat(api.requests.single().username).isEqualTo("ana")
    }

    @Test
    fun theSessionSurvivesARestartWithoutTheServer() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val firstRun = Job()
        repository(scope = CoroutineScope(StandardTestDispatcher(testScheduler) + firstRun))
            .signIn("ana", SessionFakes.secret())
        firstRun.cancel()
        firstRun.join()

        val offline = FakeAuthApi { throw IOException("offline") }
        val restarted = SessionRepository(offline, SessionFakes.store(file(), backgroundScope), SessionFakes.clock)

        assertThat(restarted.session.first()).isNotNull()
        assertThat(offline.requests).isEqualTo(emptyList())
    }

    @Test
    fun aSessionWhoseRefreshTokenExpiredIsGone() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val store = SessionFakes.store(file(), backgroundScope)
        SessionRepository(api, store, SessionFakes.clock).signIn("ana", SessionFakes.secret())

        val expired = SessionFakes.clockAt(SessionFakes.NOW.plusSeconds(SessionFakes.THIRTY_DAYS))

        assertThat(SessionRepository(api, store, expired).session.first()).isNull()
    }

    private fun file() = folder.root.resolve("session.pb")

    private fun TestScope.repository(scope: CoroutineScope = backgroundScope) =
        SessionRepository(api, SessionFakes.store(file(), scope), SessionFakes.clock)
}
