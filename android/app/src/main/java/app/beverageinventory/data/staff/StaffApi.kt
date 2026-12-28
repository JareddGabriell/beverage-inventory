package app.beverageinventory.data.staff

import app.beverageinventory.data.network.Authenticated
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** The staff management endpoints of the server (#52). They take the manager's token only: staff gets a 403. */
interface StaffApi {
    /** Every staff member, active or not, by name. */
    @GET("staff")
    suspend fun list(): List<StaffResponse>

    /** 204, also when the member is already inactive, so a retry succeeds. */
    @POST("staff/{id}/deactivate")
    suspend fun deactivate(@Path("id") id: String): Response<Unit>

    /** A new invite with its code, which the server returns this once. */
    @POST("staff/invites")
    suspend fun createInvite(@Body request: CreateInviteRequest): CreatedInviteResponse
}

@Serializable
data class StaffResponse(val id: String, val name: String, val username: String, val active: Boolean) {
    /** Leaves the name and the username out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "StaffResponse(id=$id, active=$active)"
}

/** A reset invite for the member [staffId]; without it, which is then not sent, a new-staff invite. */
@Serializable
data class CreateInviteRequest(val staffId: String? = null)

/** The kind the server also sends is not read: it is the one that was asked for. */
@Serializable
data class CreatedInviteResponse(val code: String, val expiresAt: String) {
    /** Leaves the code out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "CreatedInviteResponse(expiresAt=$expiresAt)"
}

@Module
@InstallIn(SingletonComponent::class)
object StaffModule {

    @Provides
    @Singleton
    fun staffApi(@Authenticated retrofit: Retrofit): StaffApi = retrofit.create(StaffApi::class.java)
}
