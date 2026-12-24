package app.beverageinventory.data.session

import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

/** The auth endpoints of the server. */
interface AuthApi {
    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): TokenResponse

    /** New tokens for a refresh token, which is used up. 401 when the session is over. */
    @POST("auth/refresh")
    suspend fun refresh(@Body request: RefreshRequest): TokenResponse

    /** Ends the session of a refresh token. 204 for an unknown one too, so a retry succeeds. */
    @POST("auth/logout")
    suspend fun logout(@Body request: RefreshRequest): Response<Unit>

    /** 204 once the email code is sent. */
    @POST("auth/sign-up")
    suspend fun startSignUp(@Body request: SignUpStartRequest): Response<Unit>

    /** Creates the manager and signs in. */
    @POST("auth/sign-up/confirm")
    suspend fun confirmSignUp(@Body request: SignUpConfirmRequest): TokenResponse

    /** 204 for every address, the manager's or not. */
    @POST("auth/password-reset")
    suspend fun startPasswordReset(@Body request: PasswordResetStartRequest): Response<Unit>

    /** Sets the new password and signs in. */
    @POST("auth/password-reset/confirm")
    suspend fun confirmPasswordReset(@Body request: PasswordResetConfirmRequest): TokenResponse
}

@Serializable
data class LoginRequest(val username: String, val password: String) {
    /** Leaves the credentials out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "LoginRequest"
}

@Serializable
data class RefreshRequest(val refreshToken: String) {
    /** Leaves the token out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "RefreshRequest"
}

/** The manager-to-be, with the [id] the app generated and the install code of the server. */
@Serializable
data class SignUpStartRequest(
    val id: String,
    val installCode: String,
    val name: String,
    val email: String,
    val username: String,
    val password: String,
) {
    /** Leaves the codes and the personal data out (security.md). */
    override fun toString(): String = "SignUpStartRequest(id=$id)"
}

@Serializable
data class SignUpConfirmRequest(val id: String, val code: String) {
    /** Leaves the code out (security.md). */
    override fun toString(): String = "SignUpConfirmRequest(id=$id)"
}

@Serializable
data class PasswordResetStartRequest(val email: String) {
    /** Leaves the email out (security.md). */
    override fun toString(): String = "PasswordResetStartRequest"
}

@Serializable
data class PasswordResetConfirmRequest(val email: String, val code: String, val newPassword: String) {
    /** Leaves every field out (security.md). */
    override fun toString(): String = "PasswordResetConfirmRequest"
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
