package app.beverageinventory.data.session

import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.Json
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response

/** Test doubles for the session: the Keystore and the server are the edges that are faked. */
object SessionFakes {
    val NOW: Instant = Instant.parse("2026-03-14T12:00:00Z")
    val clock: Clock = Clock.fixed(NOW, ZoneOffset.UTC)
    const val THIRTY_DAYS = 30L * 24 * 60 * 60

    /** Invented data (security.md). */
    const val USERNAME = "ana.souza"

    val json = Json { ignoreUnknownKeys = true }

    fun clockAt(instant: Instant): Clock = Clock.fixed(instant, ZoneOffset.UTC)

    /** A random value for a token or a password, so no credential is a literal (testing.md). */
    fun secret(): String = UUID.randomUUID().toString()

    fun tokenResponse(
        access: String = secret(),
        refresh: String = secret(),
        userId: String = UUID.randomUUID().toString(),
        role: String = "staff",
    ): TokenResponse = TokenResponse(
        accessToken = access,
        tokenType = "Bearer",
        expiresIn = 900,
        refreshToken = refresh,
        refreshExpiresIn = THIRTY_DAYS,
        user = UserResponse(id = userId, username = USERNAME, role = role),
    )

    /** A session as a login at [NOW] stores it. */
    fun session(
        refreshExpiresAt: Instant = NOW.plusSeconds(THIRTY_DAYS),
        role: String = "staff",
    ): Session = Session(
        accessToken = secret(),
        refreshToken = secret(),
        refreshExpiresAtEpochSecond = refreshExpiresAt.epochSecond,
        userId = UUID.randomUUID().toString(),
        username = USERNAME,
        role = role,
    )

    /** The answer to a start that sent its code. */
    fun noContent(): Response<Unit> = Response.success(204, Unit)

    /** The refusal of a start: Retrofit returns it, because the call returns a Response. */
    fun refusal(code: Int, retryAfter: String? = null, body: String = "{}"): Response<Unit> {
        val refused = httpError(code, retryAfter).response()!!
        return Response.error(body.toResponseBody(), refused.raw())
    }

    /** The problem details of a refusal that names fields, as the server sends them. */
    fun problemNaming(vararg fields: String): String = fields.joinToString(
        prefix = """{"title":"x","status":400,"requestId":"r-1","errors":[""",
        postfix = "]}",
    ) { """{"field":"$it","message":"is taken"}""" }

    /** The error Retrofit throws for an HTTP status that is not 2xx. */
    fun httpError(code: Int, retryAfter: String? = null, body: String = "{}"): HttpException {
        val raw = okhttp3.Response.Builder()
            .request(Request.Builder().url("http://localhost/auth/login").build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("error")
            .apply { if (retryAfter != null) header("Retry-After", retryAfter) }
            .build()
        return HttpException(Response.error<Any>(body.toResponseBody(), raw))
    }

    /**
     * A DataStore on [file], encrypted with [cipher], whose coroutines run in [scope].
     *
     * LANDMINE: a test that writes the session twice needs Robolectric
     * (AndroidJUnit4). In a plain JVM test the API level is 0, so DataStore
     * replaces the file with File.renameTo, which fails on Windows when the
     * file exists ("Unable to rename") and works in CI.
     */
    fun store(file: File, scope: CoroutineScope, cipher: SessionCipher = XorCipher()): DataStore<Session?> =
        DataStoreFactory.create(serializer = SessionSerializer(cipher, json), scope = scope, produceFile = { file })
}

/** Stands in for the Keystore cipher: it changes every byte, so no plaintext reaches the file. */
class XorCipher : SessionCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = xor(plaintext)

    override fun decrypt(ciphertext: ByteArray): ByteArray = xor(ciphertext)

    private fun xor(bytes: ByteArray) = ByteArray(bytes.size) { (bytes[it].toInt() xor 0x5A).toByte() }
}

/** A cipher whose key is gone, as after a backup restored on another device. */
class LostKeyCipher : SessionCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = plaintext

    override fun decrypt(ciphertext: ByteArray): ByteArray = throw GeneralSecurityException("key not found")
}

/** A cipher whose Keystore fails, as the AndroidKeyStore daemon can (a RuntimeException). */
class FailingKeystoreCipher : SessionCipher {
    override fun encrypt(plaintext: ByteArray): ByteArray = throw java.security.ProviderException("keystore")

    override fun decrypt(ciphertext: ByteArray): ByteArray = throw java.security.ProviderException("keystore")
}

/** A session that is kept in memory only, for the tests of whole screens. */
class InMemoryStore(session: Session? = null) : DataStore<Session?> {
    override val data = MutableStateFlow(session)

    override suspend fun updateData(transform: suspend (t: Session?) -> Session?): Session? =
        transform(data.value).also { data.value = it }
}

/** A DataStore whose file cannot be read. */
class UnreadableStore(private val failure: Exception = IOException("read")) : DataStore<Session?> {
    override val data: kotlinx.coroutines.flow.Flow<Session?> = kotlinx.coroutines.flow.flow { throw failure }

    override suspend fun updateData(transform: suspend (t: Session?) -> Session?): Session? = throw IOException("write")
}

/** A DataStore whose first read fails, as a disk does now and then; the reads after it work. */
class FlakyStore(private val store: DataStore<Session?>) : DataStore<Session?> by store {
    private var failed = false

    override val data: kotlinx.coroutines.flow.Flow<Session?> = kotlinx.coroutines.flow.flow {
        if (!failed) {
            failed = true
            throw IOException("read")
        }
        store.data.collect { emit(it) }
    }
}

/** The server: answers each login with [answer] and records the requests. */
class FakeAuthApi(var answer: suspend (LoginRequest) -> TokenResponse = { throw IOException("offline") }) : AuthApi {
    val requests = mutableListOf<LoginRequest>()

    override suspend fun login(request: LoginRequest): TokenResponse {
        requests += request
        return answer(request)
    }

    val refreshes = mutableListOf<RefreshRequest>()

    /** Answers a refresh. */
    var refreshed: suspend () -> TokenResponse = { throw IOException("offline") }

    override suspend fun refresh(request: RefreshRequest): TokenResponse {
        refreshes += request
        return refreshed()
    }

    val logouts = mutableListOf<RefreshRequest>()

    /** Answers a logout. */
    var loggedOut: suspend () -> Response<Unit> = { throw IOException("offline") }

    override suspend fun logout(request: RefreshRequest): Response<Unit> {
        logouts += request
        return loggedOut()
    }

    val signUpStarts = mutableListOf<SignUpStartRequest>()
    val signUpConfirms = mutableListOf<SignUpConfirmRequest>()
    val resetStarts = mutableListOf<PasswordResetStartRequest>()
    val resetConfirms = mutableListOf<PasswordResetConfirmRequest>()

    /** Answers the start of a sign-up, the manager's or a staff member's, or of a password reset. */
    var start: suspend () -> Response<Unit> = { throw IOException("offline") }

    /** Answers the confirmation of a sign-up or of a password reset. */
    var confirm: suspend () -> TokenResponse = { throw IOException("offline") }

    override suspend fun startSignUp(request: SignUpStartRequest): Response<Unit> {
        signUpStarts += request
        return start()
    }

    override suspend fun confirmSignUp(request: SignUpConfirmRequest): TokenResponse {
        signUpConfirms += request
        return confirm()
    }

    override suspend fun startPasswordReset(request: PasswordResetStartRequest): Response<Unit> {
        resetStarts += request
        return start()
    }

    override suspend fun confirmPasswordReset(request: PasswordResetConfirmRequest): TokenResponse {
        resetConfirms += request
        return confirm()
    }

    val inviteChecks = mutableListOf<InviteCodeRequest>()
    val inviteRedeems = mutableListOf<RedeemInviteRequest>()

    /** Answers the check of an invite code. */
    var checked: suspend () -> InviteCheckResponse = { throw IOException("offline") }

    override suspend fun checkInvite(request: InviteCodeRequest): InviteCheckResponse {
        inviteChecks += request
        return checked()
    }

    /** Answers the redeem of an invite code, as [confirm] answers the other confirmations. */
    override suspend fun redeemInvite(request: RedeemInviteRequest): TokenResponse {
        inviteRedeems += request
        return confirm()
    }

    val staffSignUpStarts = mutableListOf<StaffSignUpRequest>()
    val staffSignUpConfirms = mutableListOf<SignUpConfirmRequest>()

    override suspend fun startStaffSignUp(request: StaffSignUpRequest): Response<Unit> {
        staffSignUpStarts += request
        return start()
    }

    override suspend fun confirmStaffSignUp(request: SignUpConfirmRequest): TokenResponse {
        staffSignUpConfirms += request
        return confirm()
    }
}
