package app.beverageinventory.data.session

import app.beverageinventory.data.network.NetworkModule
import assertk.assertThat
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

    private fun api(): AuthApi = SessionModule.authApi(
        NetworkModule.retrofit(OkHttpClient(), NetworkModule.json()).newBuilder().baseUrl(server.url("/")).build(),
    )

    // A field the server adds later ("addedLater") must not break decoding.
    private fun responseBody(access: String, refresh: String) =
        """{"accessToken":"$access","tokenType":"Bearer","expiresIn":900,"refreshToken":"$refresh",""" +
            """"refreshExpiresIn":${SessionFakes.THIRTY_DAYS},"addedLater":1,""" +
            """"user":{"id":"$USER_ID","name":"${SessionFakes.NAME}","role":"manager"}}"""

    private fun json(body: String): MockResponse =
        MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()

    private companion object {
        const val USER_ID = "8f1c2a7e-3b4d-4e5f-9a6b-7c8d9e0f1a2b"
    }
}
