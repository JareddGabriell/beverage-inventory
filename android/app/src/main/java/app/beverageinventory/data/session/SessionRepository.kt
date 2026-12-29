package app.beverageinventory.data.session

import androidx.datastore.core.DataStore
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.ProviderException
import java.time.Clock
import java.time.Duration
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/** How long the server asks to wait (Retry-After, in seconds); null when it does not say. */
internal fun HttpException.retryAfter(): Duration? =
    response()?.headers()?.get("Retry-After")?.toLongOrNull()?.let(Duration::ofSeconds)

/** The whole minutes to tell a person to wait: never less than the real wait. */
fun Duration.roundedUpToMinutes(): Long = plusSeconds(SECONDS_PER_MINUTE - 1).toMinutes()

private const val SECONDS_PER_MINUTE = 60L

/** What a login attempt ended with. */
sealed interface SignInResult {
    data object SignedIn : SignInResult

    data object WrongCredentials : SignInResult

    /** Too many failed attempts; [retryAfter] is null when the server did not say for how long. */
    data class Locked(val retryAfter: Duration?) : SignInResult

    /** The server could not be reached. The first login of a device needs a connection. */
    data object NoConnection : SignInResult

    /** Any other answer of the server. */
    data object Failed : SignInResult
}

/** What a refresh ended with. */
sealed interface RefreshResult {
    /** There is a newer access token to try again with. */
    data class Refreshed(val accessToken: String) : RefreshResult {
        /** Leaves the token out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "Refreshed"
    }

    /** Nobody is signed in, or the server refused the refresh token: only a new login helps. */
    data object SignedOut : RefreshResult

    /** The server did not answer, or the answer could not be stored. The session stays, for a later try. */
    data object Unavailable : RefreshResult
}

/** The signed-in session: the login, and the stored session the app opens with, offline included. */
@Singleton
class SessionRepository @Inject constructor(
    private val api: AuthApi,
    private val store: DataStore<Session?>,
    private val clock: Clock,
) {
    private val refreshing = Mutex()

    /** How many refreshes could not be done. It only tells a waiting call that the one it waited for failed. */
    @Volatile
    private var failedRefreshes = 0

    /**
     * The stored session, or null when there is none, its refresh token has
     * expired, or the file cannot be read (the user signs in again).
     *
     * After a failed read the file is read again, so the flow never ends.
     * Whoever watches it for the life of the process, such as SyncTrigger,
     * would otherwise miss the logins that follow.
     */
    val session: Flow<Session?> = store.data
        .map { stored -> stored?.takeIf { clock.instant().epochSecond < it.refreshExpiresAtEpochSecond } }
        .retryWhen { failure, _ ->
            if (failure !is IOException) return@retryWhen false
            emit(null)
            delay(READ_AGAIN_MILLIS)
            true
        }

    /**
     * Signs in on the server and stores the session. Nothing is stored when
     * the login fails. The username goes without surrounding spaces, which a
     * phone keyboard can add.
     */
    suspend fun signIn(username: String, password: String): SignInResult {
        val response = try {
            api.login(LoginRequest(username.trim(), password))
        } catch (e: HttpException) {
            return when (e.code()) {
                HTTP_UNAUTHORIZED -> SignInResult.WrongCredentials
                HTTP_TOO_MANY_REQUESTS -> SignInResult.Locked(e.retryAfter())
                else -> SignInResult.Failed
            }
        } catch (_: IOException) {
            return SignInResult.NoConnection
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Any other failure of the call is a failed login, never a crash:
            // a body that does not decode (a captive portal answering with
            // HTML, for example) or an empty one.
            return SignInResult.Failed
        }
        return if (store(response)) SignInResult.SignedIn else SignInResult.Failed
    }

    /**
     * Stores the session of a [response], which signs the user in. False when
     * it could not be written: the disk, or the Keystore, failed.
     */
    suspend fun store(response: TokenResponse): Boolean {
        val session = response.toSession()
        return write { session }
    }

    private fun TokenResponse.toSession() = Session(
        accessToken = accessToken,
        refreshToken = refreshToken,
        refreshExpiresAtEpochSecond = clock.instant().epochSecond + refreshExpiresIn,
        userId = user.id,
        username = user.username,
        role = user.role,
    )

    private suspend fun write(change: (Session?) -> Session?): Boolean {
        try {
            store.updateData { change(it) }
        } catch (_: IOException) {
            return false
        } catch (_: GeneralSecurityException) {
            return false
        } catch (_: ProviderException) {
            return false
        }
        return true
    }

    /**
     * Signs out on this device, offline included. The outbox is not touched:
     * the next user to sign in sends it (offline-sync.md). The server is told
     * to end the session too, but only if it can be reached; otherwise the
     * refresh token, which this device no longer has, expires there by itself.
     *
     * The caller's screen goes away with the session, so this does not stop
     * when the caller is cancelled.
     */
    suspend fun signOut() = withContext(NonCancellable) {
        var ended: Session? = null
        val written = write { stored ->
            ended = stored
            null
        }
        if (written) ended?.let { revoke(it) }
    }

    private suspend fun revoke(session: Session) {
        try {
            api.logout(RefreshRequest(session.refreshToken))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The user is already signed out here.
        }
    }

    /** The access token to send, or null when nobody is signed in. Throws an IOException when the file cannot be read. */
    suspend fun accessToken(): String? = store.data.first()?.accessToken

    /**
     * Gets a new access token after the server refused [refusedAccessToken].
     * Calls that were refused at the same time wait for each other here, so
     * the first one refreshes and the others get its result. A refused
     * refresh ends the session; any other failure keeps it.
     *
     * LANDMINE: a call of the previous user that is still on its way when the
     * next one signs in gets the token of the next one. That is right for the
     * outbox, which whoever is signed in sends, with the author in each
     * payload. A request that acts for its sender must not rely on it.
     */
    suspend fun refresh(refusedAccessToken: String): RefreshResult {
        val failedBefore = failedRefreshes
        return refreshing.withLock {
            val result = try {
                val current = store.data.first()
                when {
                    current == null -> RefreshResult.SignedOut
                    current.accessToken != refusedAccessToken -> RefreshResult.Refreshed(current.accessToken)
                    failedRefreshes != failedBefore -> RefreshResult.Unavailable
                    else -> rotate(current)
                }
            } catch (_: IOException) {
                RefreshResult.Unavailable
            }
            if (result == RefreshResult.Unavailable) failedRefreshes++
            result
        }
    }

    private suspend fun rotate(current: Session): RefreshResult {
        val request = RefreshRequest(current.refreshToken)
        val response = try {
            try {
                api.refresh(request)
            } catch (_: IOException) {
                // LANDMINE: the answer may be what was lost, with the token
                // already used up. The server takes a used token again for 60
                // seconds, then revokes the session (security.md), so try
                // once more now and not only when the caller comes back.
                api.refresh(request)
            }
        } catch (e: HttpException) {
            if (e.code() != HTTP_UNAUTHORIZED) return RefreshResult.Unavailable
            return replace(current, null)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // No connection, or a body that does not decode, as in signIn.
            return RefreshResult.Unavailable
        }
        return replace(current, response.toSession())
    }

    /**
     * Puts [next] in the place of the session that was refreshed, unless that
     * one is gone: its user signed out during the refresh, and someone else
     * may have signed in.
     */
    private suspend fun replace(refreshed: Session, next: Session?): RefreshResult {
        var replaced = false
        val written = write { stored ->
            replaced = stored?.refreshToken == refreshed.refreshToken
            if (replaced) next else stored
        }
        return when {
            !written -> RefreshResult.Unavailable
            replaced && next != null -> RefreshResult.Refreshed(next.accessToken)
            else -> RefreshResult.SignedOut
        }
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_TOO_MANY_REQUESTS = 429
        const val READ_AGAIN_MILLIS = 5_000L
    }
}
