package app.beverageinventory.data.session

import app.beverageinventory.di.IoDispatcher
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.ExecutionException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.future.future
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route

/**
 * Signs the requests to the protected endpoints, and refreshes the session
 * when the server answers 401.
 *
 * The caller gets a 401 only when the session is over, or when the server
 * refuses the new token too. When the refresh could not be done (no
 * connection, for example) the call fails with an IOException, so a worker
 * can try again later.
 */
@Singleton
class SessionAuthenticator @Inject constructor(
    private val sessions: SessionRepository,
    @IoDispatcher ioDispatcher: CoroutineDispatcher,
) : Interceptor, Authenticator {

    // Not the scope of the call: once the server rotated the tokens, the new
    // ones must be stored even if the caller is gone.
    private val scope = CoroutineScope(ioDispatcher + SupervisorJob())

    override fun intercept(chain: Interceptor.Chain): Response {
        val token = await { sessions.accessToken() } ?: return chain.proceed(chain.request())
        return chain.proceed(chain.request().signedWith(token))
    }

    override fun authenticate(route: Route?, response: Response): Request? {
        // LANDMINE: without this header the request was made signed out, or
        // OkHttp removed it while following a redirect to another host. A
        // token added here would go to that host.
        val refused = response.request.header(AUTHORIZATION)?.removePrefix(BEARER) ?: return null
        if (response.wasRefusedBefore()) return null
        return when (val result = await { sessions.refresh(refused) }) {
            is RefreshResult.Refreshed -> response.request.signedWith(result.accessToken)
            RefreshResult.SignedOut -> null
            RefreshResult.Unavailable -> throw IOException("The session could not be refreshed")
        }
    }

    private fun Request.signedWith(token: String): Request =
        newBuilder().header(AUTHORIZATION, BEARER + token).build()

    private fun Response.wasRefusedBefore(): Boolean =
        generateSequence(priorResponse) { it.priorResponse }.any { it.code == HTTP_UNAUTHORIZED }

    /**
     * Waits for [block]. OkHttp calls this class on the thread of the call
     * and needs the answer there, so that thread has to block. Never run a
     * call of this client with execute() on the main thread.
     *
     * Only an IOException may leave: OkHttp rethrows anything else on its own
     * thread, which crashes the app.
     */
    private fun <T> await(block: suspend () -> T): T = try {
        scope.future { block() }.get()
    } catch (e: ExecutionException) {
        throw e.cause as? IOException ?: IOException("The session could not be read", e.cause)
    } catch (e: CancellationException) {
        throw IOException("The session could not be read", e)
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        throw InterruptedIOException("Interrupted while waiting for the session")
    }

    private companion object {
        const val AUTHORIZATION = "Authorization"
        const val BEARER = "Bearer "
        const val HTTP_UNAUTHORIZED = 401
    }
}
