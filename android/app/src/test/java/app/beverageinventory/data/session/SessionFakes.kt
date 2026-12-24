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
    const val NAME = "Ana Souza"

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
        user = UserResponse(id = userId, name = NAME, role = role),
    )

    /** A session as a login at [NOW] stores it. */
    fun session(refreshExpiresAt: Instant = NOW.plusSeconds(THIRTY_DAYS)): Session = Session(
        accessToken = secret(),
        refreshToken = secret(),
        refreshExpiresAtEpochSecond = refreshExpiresAt.epochSecond,
        userId = UUID.randomUUID().toString(),
        name = NAME,
        role = "staff",
    )

    /** The error Retrofit throws for an HTTP status that is not 2xx. */
    fun httpError(code: Int, retryAfter: String? = null): HttpException {
        val raw = okhttp3.Response.Builder()
            .request(Request.Builder().url("http://localhost/auth/login").build())
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("error")
            .apply { if (retryAfter != null) header("Retry-After", retryAfter) }
            .build()
        return HttpException(Response.error<Any>("{}".toResponseBody(), raw))
    }

    /** A DataStore on [file], encrypted with [cipher], whose coroutines run in [scope]. */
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

/** A DataStore whose file cannot be read. */
class UnreadableStore : DataStore<Session?> {
    override val data: kotlinx.coroutines.flow.Flow<Session?> = kotlinx.coroutines.flow.flow { throw IOException("read") }

    override suspend fun updateData(transform: suspend (t: Session?) -> Session?): Session? = throw IOException("write")
}

/** The server: answers each login with [answer] and records the requests. */
class FakeAuthApi(var answer: suspend (LoginRequest) -> TokenResponse = { throw IOException("offline") }) : AuthApi {
    val requests = mutableListOf<LoginRequest>()

    override suspend fun login(request: LoginRequest): TokenResponse {
        requests += request
        return answer(request)
    }
}
