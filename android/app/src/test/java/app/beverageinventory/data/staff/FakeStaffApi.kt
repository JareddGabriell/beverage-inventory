package app.beverageinventory.data.staff

import java.io.IOException
import retrofit2.Response

/** The staff endpoints of the server: answers with what a test sets, offline until then, and records the requests. */
class FakeStaffApi : StaffApi {
    var listed: suspend () -> List<StaffResponse> = { throw IOException("offline") }
    var deactivated: suspend () -> Response<Unit> = { throw IOException("offline") }
    var invited: suspend () -> CreatedInviteResponse = { throw IOException("offline") }

    var lists = 0
    val deactivations = mutableListOf<String>()
    val invites = mutableListOf<CreateInviteRequest>()

    override suspend fun list(): List<StaffResponse> {
        lists++
        return listed()
    }

    override suspend fun deactivate(id: String): Response<Unit> {
        deactivations += id
        return deactivated()
    }

    override suspend fun createInvite(request: CreateInviteRequest): CreatedInviteResponse {
        invites += request
        return invited()
    }

    /** Invented data (security.md). */
    companion object {
        /** An invented invite code. */
        const val CODE = "ABCD-EFGH-IJKL"

        val bruno = StaffResponse("5b0e8f7a-1c2d-4e3f-8a9b-0c1d2e3f4a5b", "Bruno Lima", "bruno.lima", active = true)
        val carla = StaffResponse("6c1f9a8b-2d3e-4f5a-9b0c-1d2e3f4a5b6c", "Carla Dias", "carla.dias", active = false)
        val invite = CreatedInviteResponse(CODE, "2026-03-17T12:00:00Z")
    }
}
