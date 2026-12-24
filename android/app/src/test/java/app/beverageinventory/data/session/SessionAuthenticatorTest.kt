package app.beverageinventory.data.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.network.NetworkModule
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import java.io.IOException
import java.util.concurrent.CountDownLatch
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Request
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import retrofit2.Response
import retrofit2.http.GET

/**
 * The client of the protected endpoints against a MockWebServer: the token on
 * each request, and what a 401 does to the session. It runs on real threads,
 * as OkHttp does; the tests wait for answers, never for time.
 */
@RunWith(AndroidJUnit4::class)
class SessionAuthenticatorTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val auth = FakeAuthServer()
    private val server = MockWebServer().apply { dispatcher = auth }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store by lazy { SessionFakes.store(folder.root.resolve("session.pb"), scope) }

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
    }

    @Test
    fun aRequestCarriesTheAccessToken() = runTest {
        signIn()

        assertThat(api().probe().code()).isEqualTo(204)

        assertThat(sentTokens()).containsExactly("Bearer ${auth.current?.accessToken}")
        assertThat(auth.refreshes.get()).isEqualTo(0)
    }

    @Test
    fun withoutASessionNoTokenIsSentAndNothingIsRefreshed() = runTest {
        assertThat(api().probe().code()).isEqualTo(401)

        assertThat(sentTokens()).containsExactly(null)
        assertThat(auth.refreshes.get()).isEqualTo(0)
    }

    /** Five is how many calls OkHttp runs at once for one host; the others start as those end. */
    @Test
    fun parallel401sCauseOneRefresh() = runTest {
        signInWithAnOldAccessToken()
        auth.refusedTogether = CountDownLatch(5)
        val api = api()

        val codes = List(8) { async { api.probe().code() } }.awaitAll()

        assertThat(codes).isEqualTo(List(8) { 204 })
        assertThat(auth.refreshes.get()).isEqualTo(1)
        assertThat(store.data.first()?.accessToken).isEqualTo(auth.current?.accessToken)
        assertThat(store.data.first()?.refreshToken).isEqualTo(auth.current?.refreshToken)
    }

    @Test
    fun aRefusedRefreshEndsTheSessionOnce() = runTest {
        signIn()
        auth.current = null
        auth.refusedTogether = CountDownLatch(5)
        val api = api()

        val codes = List(5) { async { api.probe().code() } }.awaitAll()

        assertThat(codes).isEqualTo(List(5) { 401 })
        assertThat(auth.refreshes.get()).isEqualTo(1)
        assertThat(store.data.first()).isNull()
    }

    /** A bad connection must not sign anyone out: they could not sign in again without one. */
    @Test
    fun aLostConnectionInTheRefreshKeepsTheSession() = runTest {
        signInWithAnOldAccessToken()
        val before = store.data.first()
        auth.refreshAnswer = { MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build() }

        assertFailure { api().probe() }.isInstanceOf<IOException>()

        assertThat(store.data.first()).isEqualTo(before)
    }

    @Test
    fun aServerErrorInTheRefreshKeepsTheSession() = runTest {
        signInWithAnOldAccessToken()
        val before = store.data.first()
        auth.refreshAnswer = { FakeAuthServer.status(503) }

        assertFailure { api().probe() }.isInstanceOf<IOException>()

        assertThat(store.data.first()).isEqualTo(before)
    }

    /** A captive portal answers 200 with its own page. */
    @Test
    fun aRefreshAnswerThatDoesNotDecodeKeepsTheSession() = runTest {
        signInWithAnOldAccessToken()
        val before = store.data.first()
        auth.refreshAnswer = { MockResponse.Builder().body("<html></html>").build() }

        assertFailure { api().probe() }.isInstanceOf<IOException>()

        assertThat(store.data.first()).isEqualTo(before)
    }

    @Test
    fun aNewTokenThatIsRefusedTooIsNotRefreshedAgain() = runTest {
        signIn()
        auth.acceptsTokens = false

        assertThat(api().probe().code()).isEqualTo(401)

        assertThat(auth.refreshes.get()).isEqualTo(1)
        assertThat(auth.requests.size).isEqualTo(2)
    }

    /** As a captive portal could do. OkHttp drops the token on the way; the 401 must not bring it back. */
    @Test
    fun a401FromAnotherHostGetsNoToken() = runTest {
        signIn()
        val portal = FakeAuthServer().apply { current = null }
        MockWebServer().use { other ->
            other.dispatcher = portal
            other.start()
            auth.redirectTo = other.url("/login").toString()

            assertThat(api().probe().code()).isEqualTo(401)

            assertThat(portal.requests.map { it.headers["Authorization"] }).containsExactly(null)
            assertThat(auth.refreshes.get()).isEqualTo(0)
        }
    }

    /** OkHttp rethrows anything else on its own thread, which would crash the app. */
    @Test
    fun aStoreThatFailsInAnyWayIsAnIOException() {
        listOf(IOException("read"), IllegalStateException("bug"), CancellationException("cancelled")).forEach { failure ->
            val sessions = SessionRepository(FakeAuthApi(), UnreadableStore(failure), SessionFakes.clock)
            val client = NetworkModule.authenticatedClient(plainClient, SessionAuthenticator(sessions, Dispatchers.IO))
            val call = client.newCall(Request.Builder().url(server.url("/probe")).build())

            assertFailure { call.execute() }.isInstanceOf<IOException>()
        }
    }

    private suspend fun signIn(tokens: TokenResponse = auth.current!!) {
        repository.store(tokens)
    }

    /** The access token expired; the refresh token still works. */
    private suspend fun signInWithAnOldAccessToken() =
        signIn(auth.current!!.copy(accessToken = SessionFakes.secret()))

    private fun sentTokens(): List<String?> = auth.requests.map { it.headers["Authorization"] }

    // Both clients come from one, as in the Hilt graph.
    private val plainClient = NetworkModule.okHttpClient()

    private val retrofit by lazy {
        NetworkModule.retrofit(plainClient, NetworkModule.json())
            .newBuilder().baseUrl(server.url("/")).build()
    }

    private val repository by lazy { SessionRepository(SessionModule.authApi(retrofit), store, SessionFakes.clock) }

    private fun api(): ProbeApi {
        val authenticator = SessionAuthenticator(repository, Dispatchers.IO)
        val client = NetworkModule.authenticatedClient(plainClient, authenticator)
        return NetworkModule.authenticatedRetrofit(retrofit, client).create(ProbeApi::class.java)
    }

    private interface ProbeApi {
        @GET("probe")
        suspend fun probe(): Response<Unit>
    }
}
