package app.beverageinventory.data.session

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.dataStoreFile
import app.beverageinventory.di.IoDispatcher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import retrofit2.Retrofit

/**
 * The session store and the auth API. The session lives in its own DataStore
 * file in app-private storage, encrypted with a Keystore key (security.md).
 *
 * LANDMINE: the backup rules exclude this file (res/xml). The Keystore key
 * never leaves the device, so a restored copy could not be decrypted, and
 * tokens must not reach a cloud backup.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class SessionModule {

    @Binds
    abstract fun sessionCipher(cipher: KeystoreSessionCipher): SessionCipher

    companion object {
        /** Under files/datastore/; the backup rules name it. */
        const val FILE_NAME = "session.pb"

        @Provides
        @Singleton
        fun sessionDataStore(
            @ApplicationContext context: Context,
            @IoDispatcher ioDispatcher: CoroutineDispatcher,
            cipher: SessionCipher,
            json: Json,
        ): DataStore<Session?> =
            DataStoreFactory.create(
                serializer = SessionSerializer(cipher, json),
                scope = CoroutineScope(ioDispatcher + SupervisorJob()),
                produceFile = { context.dataStoreFile(FILE_NAME) },
            )

        @Provides
        @Singleton
        fun authApi(retrofit: Retrofit): AuthApi {
            // The same connections and dispatcher as the client it comes from.
            val client = (retrofit.callFactory() as OkHttpClient).newBuilder()
                .addInterceptor { chain ->
                    val refresh = chain.request().url.encodedPath.endsWith("/auth/refresh")
                    (if (refresh) chain.withReadTimeout(REFRESH_SECONDS, TimeUnit.SECONDS) else chain)
                        .proceed(chain.request())
                }
                .build()
            return retrofit.newBuilder().client(client).build().create(AuthApi::class.java)
        }

        /**
         * LANDMINE: how long a refresh waits for its answer. The server takes
         * a used refresh token again for 60 seconds, counted from the first
         * use (security.md). Two tries of this (SessionRepository) and the
         * first retry of the sync (SyncScheduler) have to fit in them.
         */
        private const val REFRESH_SECONDS = 10
    }
}
