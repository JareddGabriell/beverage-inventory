package app.beverageinventory.data.network

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.BuildConfig
import app.beverageinventory.data.session.SessionAuthenticator
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNotSameInstanceAs
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.serialization.Serializable
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Authenticator
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.http.GET

/**
 * The HTTP client from the Hilt graph: Retrofit on OkHttp with
 * kotlinx.serialization, pointed at BuildConfig.SERVER_BASE_URL. The requests
 * go to a MockWebServer on localhost, never to a real server.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class NetworkModuleTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject
    lateinit var retrofit: Retrofit

    @Inject
    @Authenticated
    lateinit var authenticatedRetrofit: Retrofit

    @Inject
    lateinit var authenticator: SessionAuthenticator

    private val server = MockWebServer()

    @Before
    fun setUp() {
        hilt.inject()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun retrofitUsesTheServerBaseUrlOfTheBuildType() {
        assertThat(retrofit.baseUrl().toString()).isEqualTo(BuildConfig.SERVER_BASE_URL)
    }

    /** The auth endpoints use the plain client: a refresh must not wait for a refresh. */
    @Test
    fun onlyTheAuthenticatedClientSignsItsRequests() {
        val plain = retrofit.callFactory() as OkHttpClient
        val authenticated = authenticatedRetrofit.callFactory() as OkHttpClient

        assertThat(authenticated.interceptors).containsExactly(authenticator)
        assertThat(authenticated.authenticator).isEqualTo(authenticator)
        assertThat(authenticated.dispatcher).isNotSameInstanceAs(plain.dispatcher)
        assertThat(authenticatedRetrofit.baseUrl()).isEqualTo(retrofit.baseUrl())
        assertThat(plain.interceptors).isEmpty()
        assertThat(plain.authenticator).isEqualTo(Authenticator.NONE)
    }

    @Test
    fun responseBodyIsDecodedWithKotlinxSerialization() {
        server.enqueue(jsonResponse("""{"status":"UP"}"""))

        val probe = probeApi().probe().execute().body()

        assertThat(probe).isEqualTo(Probe(status = "UP"))
        assertThat(server.takeRequest().url.encodedPath).isEqualTo("/probe")
    }

    @Test
    fun unknownFieldsFromANewerServerAreIgnored() {
        server.enqueue(jsonResponse("""{"status":"UP","addedLater":1}"""))

        val probe = probeApi().probe().execute().body()

        assertThat(probe).isEqualTo(Probe(status = "UP"))
    }

    // Same client and converters as the graph, pointed at the local server.
    private fun probeApi(): ProbeApi =
        retrofit.newBuilder().baseUrl(server.url("/")).build().create(ProbeApi::class.java)

    private fun jsonResponse(body: String): MockResponse =
        MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build()

    private interface ProbeApi {
        @GET("probe")
        fun probe(): Call<Probe>
    }

    @Serializable
    private data class Probe(val status: String)

    /** The sign-up start answers only after the server has sent the email, which can take a while. */
    @Test
    fun aSlowAnswerIsNotTakenForALostConnection() {
        val client = NetworkModule.okHttpClient()

        assertThat(client.readTimeoutMillis).isEqualTo(30_000)
        assertThat(client.connectTimeoutMillis).isEqualTo(10_000)
    }
}
