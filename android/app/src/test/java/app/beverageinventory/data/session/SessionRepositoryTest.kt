package app.beverageinventory.data.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** Login against a fake server, and the stored session in a real DataStore file with a fake cipher. */
@RunWith(AndroidJUnit4::class)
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
                username = SessionFakes.USERNAME,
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

    /** Whoever watches the session, such as the sync, would otherwise miss every login after the failure. */
    @Test
    fun theSessionIsReadAgainAfterAFailedRead() = runTest {
        val session = SessionFakes.session()
        val repository = SessionRepository(api, FlakyStore(InMemoryStore(session)), SessionFakes.clock)

        repository.session.test {
            assertThat(awaitItem()).isNull()
            assertThat(awaitItem()).isEqualTo(session)
            cancelAndIgnoreRemainingEvents()
        }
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

    @Test
    fun signingOutEndsTheSessionHereAndOnTheServer() = runTest {
        val response = SessionFakes.tokenResponse()
        api.answer = { response }
        api.loggedOut = { SessionFakes.noContent() }
        val repository = repository()
        repository.signIn("ana", SessionFakes.secret())

        repository.signOut()

        assertThat(repository.session.first()).isNull()
        assertThat(api.logouts).containsExactly(RefreshRequest(response.refreshToken))
    }

    @Test
    fun signingOutWorksWithoutAConnection() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        api.loggedOut = { throw IOException("offline") }
        val repository = repository()
        repository.signIn("ana", SessionFakes.secret())

        repository.signOut()

        assertThat(repository.session.first()).isNull()
    }

    /** The screen that asked for it goes away with the session, before the server answers. */
    @Test
    fun theServerIsToldEvenWhenTheScreenIsGone() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val answer = CompletableDeferred<Unit>()
        var told = false
        api.loggedOut = {
            answer.await()
            told = true
            SessionFakes.noContent()
        }
        val repository = repository()
        repository.signIn("ana", SessionFakes.secret())

        val screen = launch { repository.signOut() }
        testScheduler.runCurrent()
        val asked = api.logouts.size
        screen.cancel()
        answer.complete(Unit)
        screen.join()

        // Asserted last: a failure while the sign-out still waits would hang the test.
        assertThat(asked).isEqualTo(1)
        assertThat(told).isEqualTo(true)
    }

    /** A build from before #122 stored no username (SessionSerializerTest reads its file). */
    @Test
    fun aRefreshGivesTheSessionOfAnOlderBuildItsUsername() = runTest {
        val older = SessionFakes.session().copy(username = "")
        val store = SessionFakes.store(file(), backgroundScope)
        store.updateData { older }
        val repository = SessionRepository(api, store, SessionFakes.clock)
        api.refreshed = { SessionFakes.tokenResponse(userId = older.userId) }

        repository.refresh(older.accessToken)

        assertThat(repository.session.first()?.username).isEqualTo(SessionFakes.USERNAME)
    }

    @Test
    fun aRefreshThatEndsAfterTheSignOutDoesNotBringTheSessionBack() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val store = SessionFakes.store(file(), backgroundScope)
        val repository = SessionRepository(api, store, SessionFakes.clock)
        repository.signIn("ana", SessionFakes.secret())
        api.refreshed = {
            store.updateData { null }
            SessionFakes.tokenResponse()
        }

        val result = repository.refresh(repository.accessToken()!!)

        assertThat(result).isEqualTo(RefreshResult.SignedOut)
        assertThat(repository.session.first()).isNull()
    }

    @Test
    fun aRefusedRefreshDoesNotSignOutTheNextUser() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val store = SessionFakes.store(file(), backgroundScope)
        val repository = SessionRepository(api, store, SessionFakes.clock)
        repository.signIn("ana", SessionFakes.secret())
        val next = SessionFakes.session()
        api.refreshed = {
            store.updateData { next }
            throw SessionFakes.httpError(401)
        }

        val result = repository.refresh(repository.accessToken()!!)

        assertThat(result).isEqualTo(RefreshResult.SignedOut)
        assertThat(repository.session.first()).isEqualTo(next)
    }

    /** Otherwise each waiting call would spend its own timeout, one after the other. */
    @Test
    fun callsWaitingForARefreshThatFailsDoNotTryAgain() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val repository = repository()
        repository.signIn("ana", SessionFakes.secret())
        val refused = repository.accessToken()!!
        val answer = CompletableDeferred<Unit>()
        api.refreshed = {
            answer.await()
            throw SessionFakes.httpError(503)
        }

        val results = List(5) { async { repository.refresh(refused) } }
        testScheduler.runCurrent()
        answer.complete(Unit)

        assertThat(results.awaitAll()).isEqualTo(List(5) { RefreshResult.Unavailable })
        assertThat(api.refreshes.size).isEqualTo(1)
    }

    @Test
    fun aRefreshThatFailedIsTriedAgainByALaterCall() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val repository = repository()
        repository.signIn("ana", SessionFakes.secret())
        val refused = repository.accessToken()!!
        api.refreshed = { throw SessionFakes.httpError(503) }
        repository.refresh(refused)
        val next = SessionFakes.tokenResponse()
        api.refreshed = { next }

        assertThat(repository.refresh(refused)).isEqualTo(RefreshResult.Refreshed(next.accessToken))
    }

    /** The server may have used the token up; it takes it again for 60 seconds only. */
    @Test
    fun aRefreshWhoseAnswerWasLostIsRepeatedAtOnce() = runTest {
        api.answer = { SessionFakes.tokenResponse() }
        val repository = repository()
        repository.signIn("ana", SessionFakes.secret())
        val next = SessionFakes.tokenResponse()
        api.refreshed = { if (api.refreshes.size == 1) throw IOException("lost") else next }

        val result = repository.refresh(repository.accessToken()!!)

        assertThat(result).isEqualTo(RefreshResult.Refreshed(next.accessToken))
        assertThat(api.refreshes.distinct().size).isEqualTo(1)
    }

    private fun file() = folder.root.resolve("session.pb")

    private fun TestScope.repository(scope: CoroutineScope = backgroundScope) =
        SessionRepository(api, SessionFakes.store(file(), scope), SessionFakes.clock)
}
