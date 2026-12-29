package app.beverageinventory.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** What the app root shows: the login, or the app with the stored session, offline included. */
@RunWith(AndroidJUnit4::class)
class SessionViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun withoutAStoredSessionTheLoginShows() = runTest {
        SessionViewModel(repository(FakeAuthApi(), backgroundScope)).uiState.test {
            assertThat(awaitItem()).isEqualTo(AppUiState.Loading)
            assertThat(awaitItem()).isEqualTo(AppUiState.SignedOut)
        }
    }

    @Test
    fun aLoginOpensTheAppWithTheUsername() = runTest {
        val repository = repository(FakeAuthApi { SessionFakes.tokenResponse(userId = USER_ID) }, backgroundScope)

        SessionViewModel(repository).uiState.test {
            assertThat(awaitItem()).isEqualTo(AppUiState.Loading)
            assertThat(awaitItem()).isEqualTo(AppUiState.SignedOut)
            repository.signIn("ana", SessionFakes.secret())
            assertThat(awaitItem()).isEqualTo(signedIn())
        }
    }

    @Test
    fun theStateTellsTheManagerFromStaff() = runTest {
        val repository = repository(
            FakeAuthApi { SessionFakes.tokenResponse(userId = USER_ID, role = "manager") },
            backgroundScope,
        )
        repository.signIn("ana", SessionFakes.secret())

        SessionViewModel(repository).uiState.test {
            assertThat(awaitItem()).isEqualTo(signedIn(isManager = true))
        }
    }

    @Test
    fun afterARestartOfflineTheAppOpensWithTheCachedSession() = runTest {
        signInAndStop()
        val offline = FakeAuthApi { throw IOException("offline") }

        SessionViewModel(repository(offline, backgroundScope)).uiState.test {
            assertThat(awaitItem()).isEqualTo(AppUiState.Loading)
            assertThat(awaitItem()).isEqualTo(signedIn())
        }
        assertThat(offline.requests).isEqualTo(emptyList())
    }

    @Test
    fun afterTheRefreshTokenExpiredTheLoginShowsAgain() = runTest {
        signInAndStop()
        val expired = SessionFakes.clockAt(SessionFakes.NOW.plusSeconds(SessionFakes.THIRTY_DAYS))

        SessionViewModel(repository(FakeAuthApi(), backgroundScope, expired)).uiState.test {
            assertThat(awaitItem()).isEqualTo(AppUiState.Loading)
            assertThat(awaitItem()).isEqualTo(AppUiState.SignedOut)
        }
    }

    @Test
    fun aRefusedRefreshBringsTheLoginBack() = runTest {
        val api = FakeAuthApi { SessionFakes.tokenResponse(userId = USER_ID) }
        val repository = repository(api, backgroundScope)
        repository.signIn("ana", SessionFakes.secret())
        api.refreshed = { throw SessionFakes.httpError(401) }

        SessionViewModel(repository).uiState.test {
            assertThat(awaitItem()).isEqualTo(signedIn())
            repository.refresh(repository.accessToken()!!)
            assertThat(awaitItem()).isEqualTo(AppUiState.SignedOut)
        }
    }

    @Test
    fun theSignedInStateLeavesTheUsernameOutOfItsText() {
        assertThat(signedIn().toString().contains(SessionFakes.USERNAME)).isEqualTo(false)
    }

    private fun signedIn(isManager: Boolean = false) = AppUiState.SignedIn(USER_ID, SessionFakes.USERNAME, isManager)

    /** A first run of the app that signs in, then ends (its DataStore closes). */
    private suspend fun TestScope.signInAndStop() {
        val firstRun = Job()
        repository(FakeAuthApi { SessionFakes.tokenResponse(userId = USER_ID) }, CoroutineScope(coroutineContext + firstRun))
            .signIn("ana", SessionFakes.secret())
        firstRun.cancel()
        firstRun.join()
    }

    private fun repository(api: FakeAuthApi, scope: CoroutineScope, clock: Clock = SessionFakes.clock) =
        SessionRepository(api, SessionFakes.store(folder.root.resolve("session.pb"), scope), clock)

    private companion object {
        const val USER_ID = "1c1f8a52-3f0e-4a51-9d3b-0b6f6f1f2a10"
    }
}
