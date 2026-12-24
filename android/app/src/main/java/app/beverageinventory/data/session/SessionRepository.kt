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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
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

/** The signed-in session: the login, and the stored session the app opens with, offline included. */
@Singleton
class SessionRepository @Inject constructor(
    private val api: AuthApi,
    private val store: DataStore<Session?>,
    private val clock: Clock,
) {
    /**
     * The stored session, or null when there is none, its refresh token has
     * expired, or the file cannot be read (the user signs in again).
     */
    val session: Flow<Session?> = store.data
        .map { stored -> stored?.takeIf { clock.instant().epochSecond < it.refreshExpiresAtEpochSecond } }
        .catch { if (it is IOException) emit(null) else throw it }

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
        val now = clock.instant()
        try {
            store.updateData {
                Session(
                    accessToken = response.accessToken,
                    refreshToken = response.refreshToken,
                    refreshExpiresAtEpochSecond = now.epochSecond + response.refreshExpiresIn,
                    userId = response.user.id,
                    name = response.user.name,
                    role = response.user.role,
                )
            }
        } catch (_: IOException) {
            return false
        } catch (_: GeneralSecurityException) {
            return false
        } catch (_: ProviderException) {
            return false
        }
        return true
    }

    private companion object {
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
