package app.beverageinventory.data.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.network.NetworkModule
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/**
 * A phone that several people use: the queue of one user stays through the
 * sign-out and goes out with the session of the next. The database, the
 * session file and the HTTP client are real; the server is a MockWebServer.
 * The worker that sends the queue comes with #59, so the test sends it.
 */
@RunWith(AndroidJUnit4::class)
class SharedDeviceTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val database = inMemoryDatabase()
    private val counts = CountRepository(database, OutboxWriter(database, SessionFakes.clock), NetworkModule.json())
    private val auth = FakeAuthServer()
    private val server = MockWebServer().apply { dispatcher = auth }
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val plainClient = NetworkModule.okHttpClient()
    private val retrofit by lazy {
        NetworkModule.retrofit(plainClient, NetworkModule.json()).newBuilder().baseUrl(server.url("/")).build()
    }
    private val sessions by lazy {
        val store = SessionFakes.store(folder.root.resolve("session.pb"), scope)
        SessionRepository(SessionModule.authApi(retrofit), store, SessionFakes.clock)
    }
    private val queue by lazy {
        val client = NetworkModule.authenticatedClient(plainClient, SessionAuthenticator(sessions, Dispatchers.IO))
        NetworkModule.authenticatedRetrofit(retrofit, client).create(QueueApi::class.java)
    }

    private val ana = UUID.randomUUID()
    private val bruno = UUID.randomUUID()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() {
        server.close()
        scope.cancel()
        database.close()
    }

    @Test
    fun theQueueSurvivesTheSignOutWithItsAuthor() = runTest {
        signIn(ana)
        count(ana)
        count(ana)
        val queued = database.outboxDao().pending()

        sessions.signOut()

        assertThat(sessions.session.first()).isNull()
        assertThat(database.outboxDao().pending()).isEqualTo(queued)
        assertThat(queued.map { it.authorId }).containsExactly(ana, ana)
    }

    @Test
    fun theNextUserSendsTheQueueAndEachCountKeepsItsAuthor() = runTest {
        signIn(ana)
        count(ana)
        sessions.signOut()
        val brunos = signIn(bruno)
        count(bruno)

        sendTheQueue()

        assertSentWith(brunos.accessToken, ana, bruno)
    }

    @Test
    fun theSameUserSendsTheQueueAfterSigningInAgain() = runTest {
        val before = signIn(ana)
        count(ana)
        sessions.signOut()
        val after = signIn(ana)

        sendTheQueue()

        assertThat(after.accessToken == before.accessToken).isEqualTo(false)
        assertSentWith(after.accessToken, ana)
    }

    /** A login on the server and in the app. */
    private suspend fun signIn(user: UUID): TokenResponse {
        val tokens = SessionFakes.tokenResponse(userId = user.toString())
        auth.current = tokens
        sessions.store(tokens)
        return tokens
    }

    private suspend fun count(author: UUID) {
        val count = aCount(authorId = author)
        counts.saveCount(count, listOf(anItem(count.id)))
    }

    private suspend fun sendTheQueue() = database.outboxDao().pending().forEach {
        assertThat(queue.send(Json.parseToJsonElement(it.payload).jsonObject).code()).isEqualTo(204)
    }

    private fun assertSentWith(accessToken: String, vararg authors: UUID) {
        val authorOfEach = auth.requests.map {
            Json.parseToJsonElement(it.body!!.utf8()).jsonObject.getValue("authorId").jsonPrimitive.content
        }
        assertThat(authorOfEach).containsExactly(*authors.map { it.toString() }.toTypedArray())
        assertThat(auth.requests.map { it.headers["Authorization"] }.distinct()).containsExactly("Bearer $accessToken")
    }

    private interface QueueApi {
        @POST("queue")
        suspend fun send(@Body payload: JsonObject): Response<Unit>
    }
}
