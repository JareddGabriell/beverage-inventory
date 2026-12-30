package app.beverageinventory.data.sync

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.RestaurantSettingsRepository
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.anEdit
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.anOrder
import app.beverageinventory.data.local.anOrderItem
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.data.session.FakeAuthServer
import app.beverageinventory.data.session.SessionAuthenticator
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.data.session.TokenResponse
import app.beverageinventory.testing.MovableClock
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import org.junit.rules.ExternalResource
import org.junit.rules.TemporaryFolder

/**
 * A phone and its server, as a JUnit rule. The database, the session file,
 * the HTTP client, the sender and the puller are the real ones. The server is
 * a MockWebServer that remembers the ids it applied, so a resend is a
 * duplicate, and that answers a pull with the page a test gives it.
 */
class SyncPhone(private val openDatabase: () -> AppDatabase = ::inMemoryDatabase) : ExternalResource() {
    private val folder = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val server = MockWebServer()
    private val applied = CopyOnWriteArrayList<String>()
    private lateinit var api: SyncApi

    val auth = FakeAuthServer()
    lateinit var database: AppDatabase
        private set
    lateinit var sessions: SessionRepository
        private set
    lateinit var sender: OutboxSender
        private set
    lateinit var puller: ChangePuller
        private set
    lateinit var counts: CountRepository
        private set
    lateinit var catalog: CatalogRepository
        private set

    lateinit var orders: OrderRepository
        private set
    lateinit var settings: RestaurantSettingsRepository
        private set

    /** The clock of the puller: when the pull got stuck. */
    val clock = MovableClock(SessionFakes.NOW)

    /** Every push the server got with a good token, answered or not. */
    val pushes = CopyOnWriteArrayList<PushRequest>()

    /** The result of an item; by default applied, or duplicate when it was applied before. */
    @Volatile
    var resultOf: (PushItem) -> PushResult = ::appliedOnce

    /** Changes the results before they are sent. */
    @Volatile
    var results: (List<PushResult>) -> List<PushResult> = { it }

    /** With true, the server applies the push and the connection drops before its answer. */
    @Volatile
    var losesAnswers = false

    /** Answers a push instead of applying it. */
    @Volatile
    var pushAnswer: (() -> MockResponse)? = null

    /** Runs on the server's thread when a push arrives. */
    @Volatile
    var onPush: () -> Unit = {}

    /** The since of every pull the server got with a good token, in order: null for a pull from the start. */
    val pulls = CopyOnWriteArrayList<String?>()

    /** Answers a pull from its since. By default there is no change, and the cursor stays as it was. */
    @Volatile
    var pullAnswer: (since: String?) -> MockResponse = { since -> page(emptyList(), cursor = since ?: "empty") }

    /** Runs on the server's thread when a pull arrives, before it is answered. */
    @Volatile
    var onPull: (since: String?) -> Unit = {}

    override fun before() {
        folder.create()
        auth.answer = { request -> if (request.url.encodedPath == "/sync/pull") pull(request) else push(request) }
        server.dispatcher = auth
        server.start()
        val plainClient = NetworkModule.okHttpClient()
        val retrofit = NetworkModule.retrofit(plainClient, NetworkModule.json()).newBuilder()
            .baseUrl(server.url("/"))
            .build()
        val store = SessionFakes.store(folder.root.resolve("session.pb"), scope)
        sessions = SessionRepository(SessionModule.authApi(retrofit), store, SessionFakes.clock)
        val client = NetworkModule.authenticatedClient(plainClient, SessionAuthenticator(sessions, Dispatchers.IO))
        api = SyncModule.syncApi(NetworkModule.authenticatedRetrofit(retrofit, client))
        startProcess()
    }

    private fun startProcess() {
        val json = NetworkModule.json()
        database = openDatabase()
        val outbox = OutboxWriter(database, SessionFakes.clock)
        counts = CountRepository(database, outbox, json)
        catalog = CatalogRepository(database, outbox, json)
        orders = OrderRepository(database, outbox, json)
        settings = RestaurantSettingsRepository(database, outbox, json)
        sender = OutboxSender(database, sessions, api, json)
        puller = ChangePuller(database, sessions, api, json, clock)
    }

    /** The process dies and starts again: only what is in the database file is left of the queue. */
    fun restartProcess() {
        database.close()
        startProcess()
    }

    override fun after() {
        server.close()
        scope.cancel()
        database.close()
        folder.delete()
    }

    /** A login on the server and in the app. */
    suspend fun signIn(user: UUID = UUID.randomUUID(), role: String = "staff"): TokenResponse {
        val tokens = SessionFakes.tokenResponse(userId = user.toString(), role = role)
        auth.current = tokens
        sessions.store(tokens)
        return tokens
    }

    /** Saves a count, which queues it. Returns its id. */
    suspend fun count(
        author: UUID = UUID.randomUUID(),
        productId: UUID = UUID.randomUUID(),
    ): UUID {
        val count = aCount(authorId = author)
        counts.saveCount(count, listOf(anItem(count.id, productId = productId)))
        return count.id
    }

    /** Saves an edit of a count, which queues it. Returns its id. */
    suspend fun edit(countId: UUID, author: UUID, productId: UUID = UUID.randomUUID()): UUID {
        val edit = anEdit(countId, productId, authorId = author)
        counts.saveEdit(edit)
        return edit.id
    }

    /** Saves an order made from a count, which queues it. Returns its id. */
    suspend fun order(countId: UUID, author: UUID): UUID {
        val order = anOrder(countId, authorId = author)
        orders.saveOrder(order, listOf(anOrderItem(order.id)))
        return order.id
    }

    /** Every entry on the phone, rejected ones included. */
    suspend fun queue(): List<OutboxEntryEntity> = database.outboxDao().observeAll().first()

    suspend fun pendingIds(): List<UUID> = database.outboxDao().pending().map { it.entityId }

    /** The ids of each push, in order. */
    fun pushedIds(): List<List<String>> = pushes.map { push -> push.items.map { it.id() } }

    /** Since when the pull is stuck, or null while it is not. */
    suspend fun stuckSince(): Instant? = database.syncCursorDao().observeStuckSince().first()

    /** The cursor this phone keeps, or null before its first page. */
    suspend fun cursor(): String? = database.syncCursorDao().current()

    fun appliedOnce(item: PushItem): PushResult =
        if (applied.addIfAbsent(item.id())) item.answered("applied") else item.answered("duplicate", "ALREADY_APPLIED")

    private fun push(request: RecordedRequest): MockResponse {
        val push = Json.decodeFromString<PushRequest>(request.body!!.utf8())
        pushes += push
        onPush()
        pushAnswer?.let { return it() }
        val response = PushResponse(results(push.items.map { resultOf(it) }))
        if (losesAnswers) return MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
        return MockResponse.Builder()
            .addHeader("Content-Type", "application/json")
            .body(Json.encodeToString(response))
            .build()
    }

    private fun pull(request: RecordedRequest): MockResponse {
        val since = request.url.queryParameter("since")
        pulls += since
        onPull(since)
        return pullAnswer(since)
    }
}

/** A page of GET /sync/pull, as the server writes it. */
fun page(changes: List<PulledChange>, cursor: String, hasMore: Boolean = false): MockResponse = MockResponse.Builder()
    .addHeader("Content-Type", "application/json")
    .body(Json.encodeToString(PulledPage(version = "v2", changes = changes, cursor = cursor, hasMore = hasMore)))
    .build()

/** The page as the server sends it, with its version, which the app does not read. */
@Serializable
private data class PulledPage(
    val version: String,
    val changes: List<PulledChange>,
    val cursor: String,
    val hasMore: Boolean,
)

fun PushItem.id(): String = payload.getValue("id").jsonPrimitive.content

fun PushItem.answered(result: String, reason: String? = null) = PushResult(type, id(), result, reason)
