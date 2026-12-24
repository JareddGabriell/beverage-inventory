package app.beverageinventory.data.session

import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.serialization.json.Json
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest

/**
 * The server's side of a session, for MockWebServer: /auth/refresh rotates
 * the tokens, /auth/logout revokes them, and every other path needs the
 * current access token.
 */
class FakeAuthServer : Dispatcher() {
    /** The tokens the server accepts now; null once the session is revoked. */
    @Volatile
    var current: TokenResponse? = SessionFakes.tokenResponse()

    /** Answers a refresh instead of rotating the tokens. */
    @Volatile
    var refreshAnswer: (() -> MockResponse)? = null

    /** With false, no access token is good, not even a new one. */
    @Volatile
    var acceptsTokens = true

    /** The first refused requests wait for each other here, so that all of them get a 401 at once. */
    @Volatile
    var refusedTogether = CountDownLatch(0)

    /** Sends every protected request to this address instead. */
    @Volatile
    var redirectTo: String? = null

    /** Answers a protected request whose token is good. */
    @Volatile
    var answer: (RecordedRequest) -> MockResponse = { status(204) }

    val refreshes = AtomicInteger()

    /** Every request that reached a protected path. */
    val requests = CopyOnWriteArrayList<RecordedRequest>()

    override fun dispatch(request: RecordedRequest): MockResponse = when (request.url.encodedPath) {
        "/auth/refresh" -> refresh(request)
        "/auth/logout" -> {
            current = null
            status(204)
        }
        else -> protectedPath(request)
    }

    private fun refresh(request: RecordedRequest): MockResponse {
        refreshes.incrementAndGet()
        refreshAnswer?.let { return it() }
        val sent = Json.decodeFromString<RefreshRequest>(request.body!!.utf8()).refreshToken
        val old = current?.takeIf { it.refreshToken == sent } ?: return status(401)
        val next = SessionFakes.tokenResponse(userId = old.user.id, role = old.user.role)
        current = next
        return MockResponse.Builder()
            .addHeader("Content-Type", "application/json")
            .body(Json.encodeToString(next))
            .build()
    }

    private fun protectedPath(request: RecordedRequest): MockResponse {
        requests += request
        redirectTo?.let { return MockResponse.Builder().code(302).addHeader("Location", it).build() }
        val accepted = current?.let { "Bearer ${it.accessToken}" }
        if (acceptsTokens && accepted != null && request.headers["Authorization"] == accepted) return answer(request)
        refusedTogether.countDown()
        refusedTogether.await(10, TimeUnit.SECONDS)
        return status(401)
    }

    companion object {
        fun status(code: Int): MockResponse = MockResponse.Builder().code(code).build()
    }
}
