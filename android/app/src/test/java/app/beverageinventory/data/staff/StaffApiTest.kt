package app.beverageinventory.data.staff

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.data.session.FakeAuthServer
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionAuthenticator
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.session.SessionRepository
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The staff endpoints on the wire, with the client of the protected endpoints, against a local MockWebServer. */
@RunWith(AndroidJUnit4::class)
class StaffApiTest {

    private val auth = FakeAuthServer()
    private val server = MockWebServer().apply { dispatcher = auth }

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    @Test
    fun theListIsReadWithTheManagersToken() = runTest {
        auth.answer = {
            json(
                """[{"id":"${FakeStaffApi.bruno.id}","name":"Bruno Lima","username":"bruno.lima","active":true,"addedLater":1},""" +
                    """{"id":"${FakeStaffApi.carla.id}","name":"Carla Dias","username":"carla.dias","active":false}]""",
            )
        }

        assertThat(api().list()).containsExactly(FakeStaffApi.bruno, FakeStaffApi.carla)

        val request = auth.requests.single()
        assertThat(request.line()).isEqualTo("GET /staff")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer ${auth.current?.accessToken}")
    }

    @Test
    fun aDeactivationPostsToTheMember() = runTest {
        assertThat(api().deactivate(FakeStaffApi.bruno.id).code()).isEqualTo(204)

        assertThat(auth.requests.single().line()).isEqualTo("POST /staff/${FakeStaffApi.bruno.id}/deactivate")
    }

    /** The server tells the two kinds by the staff id, which a new-staff invite leaves out. */
    @Test
    fun anInviteIsForTheMemberOrForSomeoneNew() = runTest {
        auth.answer = { json("""{"code":"ABCD-EFGH-IJKL","kind":"reset","expiresAt":"2026-03-17T12:00:00Z"}""", 201) }

        assertThat(api().createInvite(CreateInviteRequest())).isEqualTo(FakeStaffApi.invite)
        api().createInvite(CreateInviteRequest(FakeStaffApi.bruno.id))

        assertThat(auth.requests.map { it.line() }).containsExactly("POST /staff/invites", "POST /staff/invites")
        assertThat(auth.requests.map { it.body?.utf8() })
            .containsExactly("{}", """{"staffId":"${FakeStaffApi.bruno.id}"}""")
    }

    private fun RecordedRequest.line() = "$method ${url.encodedPath}"

    private fun json(body: String, code: Int = 200): MockResponse =
        MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body).build()

    /** Signed in with the tokens the server takes. */
    private fun api(): StaffApi {
        val tokens = auth.current!!
        val session = Session(
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            refreshExpiresAtEpochSecond = SessionFakes.NOW.epochSecond + SessionFakes.THIRTY_DAYS,
            userId = tokens.user.id,
            name = tokens.user.name,
            role = "manager",
        )
        val plain = NetworkModule.okHttpClient()
        val retrofit = NetworkModule.retrofit(plain, NetworkModule.json()).newBuilder().baseUrl(server.url("/")).build()
        val sessions = SessionRepository(SessionModule.authApi(retrofit), InMemoryStore(session), SessionFakes.clock)
        val client = NetworkModule.authenticatedClient(plain, SessionAuthenticator(sessions, Dispatchers.IO))
        return StaffModule.staffApi(NetworkModule.authenticatedRetrofit(retrofit, client))
    }
}
