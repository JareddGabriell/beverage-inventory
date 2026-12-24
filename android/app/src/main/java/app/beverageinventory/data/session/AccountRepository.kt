package app.beverageinventory.data.session

import java.io.IOException
import java.time.Duration
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import retrofit2.Response

/** Why a step of the manager sign-up or of the password reset failed. */
sealed interface AccountError {
    data object WrongInstallCode : AccountError

    /** The manager already exists, so nobody else can sign up. */
    data object SignUpClosed : AccountError

    /** Too many wrong install codes; [retryAfter] is null when the server did not say for how long. */
    data class Locked(val retryAfter: Duration?) : AccountError

    /** The server refused a field, such as a malformed email. */
    data object InvalidData : AccountError

    data object WrongCode : AccountError

    /** The email code expired, or a newer start replaced it. */
    data object ExpiredCode : AccountError

    /** The email code took too many wrong attempts: only a new code helps. */
    data object CodeLocked : AccountError

    /**
     * The code of a password reset is wrong, expired, used or out of attempts.
     * The server does not say which, so that it tells nobody whether the
     * address is the manager's.
     */
    data object RefusedResetCode : AccountError

    data object NoConnection : AccountError

    data object Failed : AccountError
}

/** The manager-to-be, as typed in the sign-up. */
data class NewManager(
    val id: String,
    val name: String,
    val email: String,
    val username: String,
    val password: String,
) {
    /** Leaves the password and the personal data out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "NewManager(id=$id)"
}

/**
 * The manager's account: the one-time sign-up and the password reset, each
 * confirmed with a code sent by email. A confirmation stores the session, as
 * a login does. Every function returns null once done, or why it failed.
 */
class AccountRepository @Inject constructor(
    private val api: AuthApi,
    private val sessions: SessionRepository,
) {
    /** Asks the server to email a code. The manager is created only by [confirmSignUp]. */
    suspend fun startSignUp(manager: NewManager, installCode: String): AccountError? = attempt(
        refusal = {
            when (it.code()) {
                HTTP_BAD_REQUEST -> AccountError.InvalidData
                HTTP_FORBIDDEN -> AccountError.WrongInstallCode
                HTTP_CONFLICT -> AccountError.SignUpClosed
                HTTP_TOO_MANY_REQUESTS -> AccountError.Locked(it.retryAfter())
                else -> AccountError.Failed
            }
        },
    ) {
        codeSent(
            api.startSignUp(
                SignUpStartRequest(
                    id = manager.id,
                    installCode = installCode.trim(),
                    name = manager.name.trim(),
                    email = manager.email.trim(),
                    username = manager.username.trim(),
                    password = manager.password,
                ),
            ),
        )
    }

    /** Creates the manager of the sign-up [id] and signs in. */
    suspend fun confirmSignUp(id: String, code: String): AccountError? = attempt(
        refusal = {
            when (it.code()) {
                HTTP_BAD_REQUEST -> AccountError.WrongCode
                HTTP_CONFLICT -> AccountError.SignUpClosed
                HTTP_GONE -> AccountError.ExpiredCode
                HTTP_TOO_MANY_REQUESTS -> AccountError.CodeLocked
                else -> AccountError.Failed
            }
        },
    ) {
        signedIn { api.confirmSignUp(SignUpConfirmRequest(id, code)) }
    }

    /** Asks the server to email a code, which it does only for the manager's address, without saying so. */
    suspend fun startPasswordReset(email: String): AccountError? = attempt(
        refusal = { if (it.code() == HTTP_BAD_REQUEST) AccountError.InvalidData else AccountError.Failed },
    ) {
        codeSent(api.startPasswordReset(PasswordResetStartRequest(email.trim())))
    }

    /** Sets the new password and signs in. */
    suspend fun confirmPasswordReset(email: String, code: String, newPassword: String): AccountError? = attempt(
        refusal = { if (it.code() == HTTP_BAD_REQUEST) AccountError.RefusedResetCode else AccountError.Failed },
    ) {
        signedIn { api.confirmPasswordReset(PasswordResetConfirmRequest(email.trim(), code, newPassword)) }
    }

    /** Runs one call. Any failure is an error for the screen, never a crash, as in SessionRepository.signIn. */
    private suspend fun attempt(
        refusal: (HttpException) -> AccountError,
        call: suspend () -> AccountError?,
    ): AccountError? = try {
        call()
    } catch (e: HttpException) {
        refusal(e)
    } catch (_: IOException) {
        AccountError.NoConnection
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        AccountError.Failed
    }

    /** Only a 204 means the server took the request: a captive portal answers 200 with its own page. */
    private fun codeSent(response: Response<Unit>): AccountError? {
        if (!response.isSuccessful) throw HttpException(response)
        return if (response.code() == HTTP_NO_CONTENT) null else AccountError.Failed
    }

    /**
     * Confirms and stores the session. The server uses up the code and creates
     * the session before the app gets the answer, so leaving the screen
     * meanwhile must not cancel this: the user would be back at the login,
     * with a code that no longer works.
     */
    private suspend fun signedIn(confirm: suspend () -> TokenResponse): AccountError? =
        withContext(NonCancellable) { if (sessions.store(confirm())) null else AccountError.Failed }

    private companion object {
        const val HTTP_NO_CONTENT = 204
        const val HTTP_BAD_REQUEST = 400
        const val HTTP_FORBIDDEN = 403
        const val HTTP_CONFLICT = 409
        const val HTTP_GONE = 410
        const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
