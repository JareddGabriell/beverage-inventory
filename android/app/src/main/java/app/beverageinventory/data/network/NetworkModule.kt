package app.beverageinventory.data.network

import app.beverageinventory.BuildConfig
import app.beverageinventory.data.session.SessionAuthenticator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * The HTTP client of the endpoints that need a signed-in user. The
 * unqualified one sends no token: it is for the auth endpoints.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.FIELD, AnnotationTarget.VALUE_PARAMETER, AnnotationTarget.FUNCTION)
annotation class Authenticated

/** The HTTP client: Retrofit on OkHttp, with kotlinx.serialization for JSON. */
@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {

    /**
     * Old app builds stay installed on phones for a while (offline-sync.md),
     * so a field the server adds later must not break decoding.
     */
    @Provides
    @Singleton
    fun json(): Json = Json { ignoreUnknownKeys = true }

    /**
     * The sign-up start answers only after the server has sent the email, so
     * an answer may take longer than OkHttp's 10 seconds. Connecting keeps
     * that default: without a connection, the user still knows quickly.
     */
    @Provides
    @Singleton
    fun okHttpClient(): OkHttpClient = OkHttpClient.Builder().readTimeout(Duration.ofSeconds(30)).build()

    @Provides
    @Singleton
    fun retrofit(client: OkHttpClient, json: Json): Retrofit =
        Retrofit.Builder()
            .baseUrl(BuildConfig.SERVER_BASE_URL)
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()

    /**
     * LANDMINE: the dispatcher must not be the one of [client]. OkHttp runs 5
     * calls at once per host, and each one that got a 401 keeps its place
     * while it waits for the refresh. On the same dispatcher, 5 of them would
     * leave no place for the refresh, and all would wait forever.
     */
    @Provides
    @Singleton
    @Authenticated
    fun authenticatedClient(client: OkHttpClient, authenticator: SessionAuthenticator): OkHttpClient =
        client.newBuilder()
            .dispatcher(Dispatcher())
            .addInterceptor(authenticator)
            .authenticator(authenticator)
            .build()

    @Provides
    @Singleton
    @Authenticated
    fun authenticatedRetrofit(retrofit: Retrofit, @Authenticated client: OkHttpClient): Retrofit =
        retrofit.newBuilder().client(client).build()
}
