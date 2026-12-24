package app.beverageinventory.data.sync

import app.beverageinventory.data.network.Authenticated
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.POST

/** The sync endpoints of the server. They need a signed-in user. */
interface SyncApi {
    /** Applies a batch of outbox entries: one result per item, in the order of the items. */
    @POST("sync/push")
    suspend fun push(@Body request: PushRequest): PushResponse
}

/**
 * At most 200 items (the server refuses more).
 *
 * LANDMINE: no default for [version]. The app's Json leaves default values
 * out, and the server refuses a push without a version.
 */
@Serializable
data class PushRequest(val version: String, val items: List<PushItem>) {
    /** Leaves the items out: they hold personal data (security.md). */
    override fun toString(): String = "PushRequest(version=$version, items=${items.size})"
}

/** An outbox entry: its type, and the payload as it was queued. */
@Serializable
data class PushItem(val type: String, val payload: JsonObject) {
    /** Leaves the payload out: it holds personal data (security.md). */
    override fun toString(): String = "PushItem(type=$type)"
}

@Serializable
data class PushResponse(val results: List<PushResult>)

/**
 * [result] is applied, duplicate, stale, forbidden or invalid. [reason] is a
 * stable code of the server (PushReason), null when the item applied.
 */
@Serializable
data class PushResult(
    val type: String? = null,
    val id: String? = null,
    val result: String,
    val reason: String? = null,
)

@Module
@InstallIn(SingletonComponent::class)
object SyncModule {

    @Provides
    @Singleton
    fun syncApi(@Authenticated retrofit: Retrofit): SyncApi = retrofit.create(SyncApi::class.java)
}
