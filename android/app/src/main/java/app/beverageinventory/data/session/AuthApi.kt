package app.beverageinventory.data.session

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.POST

/** The auth endpoints of the server. */
interface AuthApi {
    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): TokenResponse
}

@Serializable
data class LoginRequest(val username: String, val password: String) {
    /** Leaves the credentials out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "LoginRequest"
}

/** The answer to a login: both tokens, their lifetimes in seconds, and the user. */
@Serializable
data class TokenResponse(
    val accessToken: String,
    val tokenType: String,
    val expiresIn: Long,
    val refreshToken: String,
    val refreshExpiresIn: Long,
    val user: UserResponse,
) {
    /** Leaves the tokens and the user's name out (security.md). */
    override fun toString(): String = "TokenResponse(userId=${user.id}, role=${user.role})"
}

@Serializable
data class UserResponse(val id: String, val name: String, val role: String) {
    /** Leaves the name out (security.md). */
    override fun toString(): String = "UserResponse(id=$id, role=$role)"
}
