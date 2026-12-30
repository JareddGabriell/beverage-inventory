package app.beverageinventory.data.session

import app.beverageinventory.data.network.NetworkModule
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The login request and response on the wire, against a local MockWebServer. */
class AuthApiTest {

    private val server = MockWebServer()

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    @Test
    fun loginPostsTheCredentialsAsJson() = runTest {
        val password = SessionFakes.secret()
        server.enqueue(json(responseBody(SessionFakes.secret(), SessionFakes.secret())))

        api().login(LoginRequest("ana", password))

        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.url.encodedPath).isEqualTo("/auth/login")
        assertThat(request.body?.utf8()).isEqualTo("""{"username":"ana","password":"$password"}""")
    }

    @Test
    fun loginDecodesTheTokensAndTheUser() = runTest {
        val access = SessionFakes.secret()
        val refresh = SessionFakes.secret()
        server.enqueue(json(responseBody(access, refresh)))

        val response = api().login(LoginRequest("ana", SessionFakes.secret()))

        assertThat(response).isEqualTo(
            SessionFakes.tokenResponse(access = access, refresh = refresh, userId = USER_ID, role = "manager"),
        )
    }

    @Test
    fun refreshPostsTheRefreshTokenAndDecodesTheNewOnes() = runTest {
        val old = SessionFakes.secret()
        val access = SessionFakes.secret()
        val refresh = SessionFakes.secret()
        server.enqueue(json(responseBody(access, refresh)))

        val response = api().refresh(RefreshRequest(old))

        assertThat(response).isEqualTo(
            SessionFakes.tokenResponse(access = access, refresh = refresh, userId = USER_ID, role = "manager"),
        )
        assertPosted("/auth/refresh", """{"refreshToken":"$old"}""")
    }

    /**
     * The server takes a used refresh token again for 60 seconds. Two tries of
     * 30 seconds would use them up before the sync worker can try again.
     */
    @Test
    fun aRefreshGivesUpOnItsAnswerSoonerThanTheOtherCalls() = runTest {
        val readTimeouts = mutableListOf<Int>()
        val client = NetworkModule.okHttpClient().newBuilder()
            .addNetworkInterceptor { readTimeouts += it.readTimeoutMillis(); it.proceed(it.request()) }
            .build()
        val api = SessionModule.authApi(
            NetworkModule.retrofit(client, NetworkModule.json()).newBuilder().baseUrl(server.url("/")).build(),
        )
        repeat(2) { server.enqueue(json(responseBody(SessionFakes.secret(), SessionFakes.secret()))) }

        api.refresh(RefreshRequest(SessionFakes.secret()))
        api.login(LoginRequest("ana", SessionFakes.secret()))

        assertThat(readTimeouts).containsExactly(10_000, 30_000)
    }

    @Test
    fun logoutPostsTheRefreshToken() = runTest {
        val refresh = SessionFakes.secret()
        server.enqueue(MockResponse.Builder().code(204).build())

        assertThat(api().logout(RefreshRequest(refresh)).code()).isEqualTo(204)

        assertPosted("/auth/logout", """{"refreshToken":"$refresh"}""")
    }

    @Test
    fun startingASignUpPostsTheAccountAsJson() = runTest {
        val password = SessionFakes.secret()
        server.enqueue(MockResponse.Builder().code(204).build())

        val response = api().startSignUp(
            SignUpStartRequest(USER_ID, "ABCD-EFGH", "ana@example.com", "ana", password),
        )

        assertThat(response.code()).isEqualTo(204)
        assertPosted(
            "/auth/sign-up",
            """{"id":"$USER_ID","installCode":"ABCD-EFGH",""" +
                """"email":"ana@example.com","username":"ana","password":"$password"}""",
        )
    }

    @Test
    fun confirmingASignUpPostsTheCodeAndDecodesTheSession() = runTest {
        val access = SessionFakes.secret()
        val refresh = SessionFakes.secret()
        server.enqueue(json(responseBody(access, refresh)))

        val response = api().confirmSignUp(SignUpConfirmRequest(USER_ID, "012345"))

        assertThat(response).isEqualTo(
            SessionFakes.tokenResponse(access = access, refresh = refresh, userId = USER_ID, role = "manager"),
        )
        assertPosted("/auth/sign-up/confirm", """{"id":"$USER_ID","code":"012345"}""")
    }

    @Test
    fun startingAPasswordResetPostsTheEmail() = runTest {
        server.enqueue(MockResponse.Builder().code(204).build())

        val response = api().startPasswordReset(PasswordResetStartRequest("ana@example.com"))

        assertThat(response.code()).isEqualTo(204)
        assertPosted("/auth/password-reset", """{"email":"ana@example.com"}""")
    }

    @Test
    fun confirmingAPasswordResetPostsTheCodeAndTheNewPassword() = runTest {
        val password = SessionFakes.secret()
        server.enqueue(json(responseBody(SessionFakes.secret(), SessionFakes.secret())))

        val response = api().confirmPasswordReset(PasswordResetConfirmRequest("ana@example.com", "012345", password))

        assertThat(response.user.id).isEqualTo(USER_ID)
        assertPosted(
            "/auth/password-reset/confirm",
            """{"email":"ana@example.com","code":"012345","newPassword":"$password"}""",
        )
    }

    @Test
    fun checkingAnInvitePostsTheCodeAndDecodesWhatItIsFor() = runTest {
        server.enqueue(json("""{"kind":"reset","username":"ana","expiresAt":"2026-03-17T12:00:00Z","addedLater":1}"""))
        server.enqueue(json("""{"kind":"new-staff","username":null,"expiresAt":"2026-03-17T12:00:00Z"}"""))

        val reset = api().checkInvite(InviteCodeRequest("ABCDEFGHIJKL"))
        assertPosted("/auth/invite/check", """{"code":"ABCDEFGHIJKL"}""")
        val newStaff = api().checkInvite(InviteCodeRequest("ABCDEFGHIJKL"))

        assertThat(reset).isEqualTo(InviteCheckResponse("reset", "ana"))
        assertThat(newStaff).isEqualTo(InviteCheckResponse("new-staff", null))
    }

    @Test
    fun startingAStaffSignUpPostsTheAccountWithTheInviteCode() = runTest {
        val password = SessionFakes.secret()
        server.enqueue(MockResponse.Builder().code(204).build())

        val response = api().startStaffSignUp(
            StaffSignUpRequest("ABCDEFGHIJKL", USER_ID, "ana", "ana@example.com", password),
        )

        assertThat(response.code()).isEqualTo(204)
        assertPosted(
            "/auth/invite/sign-up",
            """{"inviteCode":"ABCDEFGHIJKL","id":"$USER_ID","username":"ana",""" +
                """"email":"ana@example.com","password":"$password"}""",
        )
    }

    @Test
    fun confirmingAStaffSignUpPostsTheIdAndTheCodeAndDecodesTheSession() = runTest {
        server.enqueue(json(responseBody(SessionFakes.secret(), SessionFakes.secret())))

        val response = api().confirmStaffSignUp(SignUpConfirmRequest(USER_ID, "012345"))

        assertThat(response.user.id).isEqualTo(USER_ID)
        assertPosted("/auth/invite/sign-up/confirm", """{"id":"$USER_ID","code":"012345"}""")
    }

    /** A reset invite keeps the account: the request carries only the code and the new password. */
    @Test
    fun redeemingAResetInvitePostsOnlyTheCodeAndThePassword() = runTest {
        val password = SessionFakes.secret()
        server.enqueue(json(responseBody(SessionFakes.secret(), SessionFakes.secret())))

        api().redeemInvite(RedeemInviteRequest("ABCDEFGHIJKL", password))

        assertPosted("/auth/invite/redeem", """{"code":"ABCDEFGHIJKL","password":"$password"}""")
    }

    private fun assertPosted(path: String, body: String) {
        val request = server.takeRequest()
        assertThat(request.method).isEqualTo("POST")
        assertThat(request.url.encodedPath).isEqualTo(path)
        assertThat(request.body?.utf8()).isEqualTo(body)
    }

    private fun api(): AuthApi = SessionModule.authApi(
        NetworkModule.retrofit(OkHttpClient(), NetworkModule.json()).newBuilder().baseUrl(server.url("/")).build(),
    )

    // A field the server adds later ("addedLater") must not break decoding.
    private fun responseBody(access: String, refresh: String) =
        """{"accessToken":"$access","tokenType":"Bearer","expiresIn":900,"refreshToken":"$refresh",""" +
            """"refreshExpiresIn":${SessionFakes.THIRTY_DAYS},"addedLater":1,""" +
            """"user":{"id":"$USER_ID","username":"${SessionFakes.USERNAME}","role":"manager"}}"""

    private fun json(body: String): MockResponse =
        MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()

    private companion object {
        const val USER_ID = "8f1c2a7e-3b4d-4e5f-9a6b-7c8d9e0f1a2b"
    }
}
