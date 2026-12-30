package app.beverageinventory.data.session

import java.io.IOException
import java.time.Duration
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import retrofit2.Response

/** Why a step of the manager sign-up, of the password reset or of a staff invite failed. */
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
     * address is of an account.
     */
    data object RefusedResetCode : AccountError

    /**
     * The staff invite code is wrong, expired, used or out of attempts. The
     * server does not say which, so that it tells nothing about the code.
     */
    data object RefusedInviteCode : AccountError

    /** The username of a new staff account is taken; the invite stays usable. */
    data object UsernameTaken : AccountError

    /** Another account has the email of a new staff account; the invite stays usable. */
    data object EmailTaken : AccountError

    /** Somebody else took the username or the email of a new staff account since its code was sent. */
    data object AccountTaken : AccountError

    /** The invite has sent all the emails it may: only another invite helps. */
    data object InviteEmailsUsedUp : AccountError

    data object NoConnection : AccountError

    data object Failed : AccountError
}

/** What the app reads of the server's problem details (RFC 9457): the fields a refusal names. */
@Serializable
private data class Problem(val errors: List<ProblemField> = emptyList())

@Serializable
private data class ProblemField(val field: String)

private val problemJson = Json { ignoreUnknownKeys = true }

/** The fields the refusal names; none when its body is not the server's. */
private fun HttpException.namedFields(): List<String> = try {
    // peek: the body can be read only once, and this is asked twice.
    val body = response()?.errorBody()?.source()?.peek()?.readUtf8().orEmpty()
    problemJson.decodeFromString<Problem>(body).errors.map { it.field }
} catch (_: SerializationException) {
    emptyList()
}

/** The manager-to-be, as typed in the sign-up. */
data class NewManager(
    val id: String,
    val email: String,
    val username: String,
    val password: String,
) {
    /** Leaves the password and the personal data out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "NewManager(id=$id)"
}

/** The staff member-to-be, as typed after the code of a new-staff invite. */
data class NewStaffAccount(
    val id: String,
    val email: String,
    val username: String,
    val password: String,
) {
    /** Leaves the password and the personal data out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "NewStaffAccount(id=$id)"
}

/** What a valid staff invite code is for. */
sealed interface Invite {
    /** Creates a staff account, once its email is confirmed. */
    data object NewStaff : Invite

    /** Sets a new password for the staff member whose login is [username], which stays. */
    data class Reset(val username: String) : Invite {
        /** Leaves the username out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "Reset"
    }
}

/** The answer to a check of an invite code: what it is for, or why it was refused. */
sealed interface InviteCheck {
    data class Valid(val invite: Invite) : InviteCheck

    data class Refused(val error: AccountError) : InviteCheck
}

/**
 * What happens to accounts before a login: the manager's one-time sign-up, the
 * sign-up of a staff member with an invite and the password reset, each
 * confirmed with a code sent by email, and the reset invites, whose code the
 * manager shares. A confirmation or a redeem stores
 * the session, as a login does. Every function but [checkInvite] returns null
 * once done, or why it failed.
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

    /** Asks the server to email a code, which it does only for the address of an account, without saying so. */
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

    /** Tells what the invite [code] is for. A wrong code uses one of the invite's attempts. */
    suspend fun checkInvite(code: String): InviteCheck = outcome(
        refusal = { if (it.code() == HTTP_BAD_REQUEST) AccountError.RefusedInviteCode else AccountError.Failed },
        failed = { InviteCheck.Refused(it) },
    ) {
        val answer = api.checkInvite(InviteCodeRequest(code))
        // A kind from a newer server, or a reset without its username, cannot be redeemed here.
        when {
            answer.kind == KIND_NEW_STAFF -> InviteCheck.Valid(Invite.NewStaff)
            answer.kind == KIND_RESET && answer.username != null -> InviteCheck.Valid(Invite.Reset(answer.username))
            else -> InviteCheck.Refused(AccountError.Failed)
        }
    }

    /**
     * Sets the new password of the reset invite [code] and signs in.
     *
     * LANDMINE: the redeem is not idempotent on the server. When it succeeds
     * and its answer is lost (NoConnection), the password changed, and a retry
     * gets RefusedInviteCode for the used code; that message points to the
     * login too. The same goes for [confirmStaffSignUp], whose retry gets
     * ExpiredCode, and then RefusedInviteCode for another start.
     */
    suspend fun redeemInvite(code: String, password: String): AccountError? = attempt(
        refusal = { if (it.code() == HTTP_BAD_REQUEST) AccountError.RefusedInviteCode else AccountError.Failed },
    ) {
        signedIn { api.redeemInvite(RedeemInviteRequest(code, password)) }
    }

    /**
     * Asks the server to email a code to the staff member-to-be of the
     * new-staff invite [inviteCode]. The account is created, and the invite
     * used up, only by [confirmStaffSignUp].
     */
    suspend fun startStaffSignUp(newStaff: NewStaffAccount, inviteCode: String): AccountError? = attempt(
        refusal = {
            when (it.code()) {
                // A malformed field names itself; a refused invite code says nothing more.
                HTTP_BAD_REQUEST ->
                    if (it.namedFields().isEmpty()) AccountError.RefusedInviteCode else AccountError.InvalidData
                HTTP_CONFLICT -> it.takenField()
                HTTP_TOO_MANY_REQUESTS -> AccountError.InviteEmailsUsedUp
                else -> AccountError.Failed
            }
        },
    ) {
        codeSent(
            api.startStaffSignUp(
                StaffSignUpRequest(
                    inviteCode = inviteCode,
                    id = newStaff.id,
                    username = newStaff.username.trim(),
                    email = newStaff.email.trim(),
                    password = newStaff.password,
                ),
            ),
        )
    }

    /** Creates the staff account of the sign-up [id] and signs in. */
    suspend fun confirmStaffSignUp(id: String, code: String): AccountError? = attempt(
        refusal = {
            when (it.code()) {
                HTTP_BAD_REQUEST -> AccountError.WrongCode
                HTTP_CONFLICT -> AccountError.AccountTaken
                HTTP_GONE -> AccountError.ExpiredCode
                HTTP_TOO_MANY_REQUESTS -> AccountError.CodeLocked
                else -> AccountError.Failed
            }
        },
    ) {
        signedIn { api.confirmStaffSignUp(SignUpConfirmRequest(id, code)) }
    }

    private fun HttpException.takenField(): AccountError = when {
        "username" in namedFields() -> AccountError.UsernameTaken
        "email" in namedFields() -> AccountError.EmailTaken
        else -> AccountError.Failed
    }

    /** Runs one call that answers with an error or null. */
    private suspend fun attempt(
        refusal: (HttpException) -> AccountError,
        call: suspend () -> AccountError?,
    ): AccountError? = outcome(refusal, failed = { it }, call)

    /**
     * Runs one call. Any failure becomes [failed] of an error for the screen,
     * never a crash, as in SessionRepository.signIn.
     */
    private suspend fun <T> outcome(
        refusal: (HttpException) -> AccountError,
        failed: (AccountError) -> T,
        call: suspend () -> T,
    ): T = try {
        call()
    } catch (e: HttpException) {
        failed(refusal(e))
    } catch (_: IOException) {
        failed(AccountError.NoConnection)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        failed(AccountError.Failed)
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
        const val KIND_NEW_STAFF = "new-staff"
        const val KIND_RESET = "reset"
    }
}
