package app.beverageinventory.data.staff

import java.io.IOException
import java.time.Instant
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import retrofit2.HttpException

/** Why a request of the staff management failed. */
enum class StaffError {
    NoConnection,

    /** The member is inactive, so there is no password to reset. */
    MemberInactive,

    Failed,
}

/** What a request of the staff management ended with. */
sealed interface StaffAnswer<out T> {
    data class Done<T>(val value: T) : StaffAnswer<T>

    data class Refused(val error: StaffError) : StaffAnswer<Nothing>
}

/** A staff member as the manager sees it. */
data class StaffMember(val id: String, val name: String, val username: String, val active: Boolean) {
    /** Leaves the name and the username out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "StaffMember(id=$id, active=$active)"
}

/** A new invite: its code, as the server groups it, and when it expires. */
data class StaffInvite(val code: String, val expiresAt: Instant) {
    /** Leaves the code out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "StaffInvite(expiresAt=$expiresAt)"
}

/**
 * The staff accounts as the manager manages them (#68). Unlike the rest of the
 * app this needs a connection and nothing is kept in Room or in the outbox:
 * the server decides who has access, the usernames are not part of the synced
 * user directory, and a code must not be stored.
 *
 * A request may be tried again with the token of whoever signed in meanwhile
 * (the LANDMINE of SessionRepository.refresh). There is one manager, and the
 * server refuses staff, so it never acts for someone else.
 */
class StaffRepository @Inject constructor(private val api: StaffApi) {
    /** Every staff member, active or not, in the order of the server. */
    suspend fun list(): StaffAnswer<List<StaffMember>> =
        answer { api.list().map { StaffMember(it.id, it.name, it.username, it.active) } }

    /**
     * Takes the member's access away. Null once done, or why it failed.
     *
     * The manager confirmed it, so leaving the screen does not cancel it: the
     * member would keep an access the manager believes is gone.
     */
    suspend fun deactivate(id: String): StaffError? = withContext(NonCancellable) {
        val answer = answer {
            val response = api.deactivate(id)
            // Only a 204 is the server's: a captive portal answers 200 with its own page.
            if (response.code() != HTTP_NO_CONTENT) throw HttpException(response)
        }
        (answer as? StaffAnswer.Refused)?.error
    }

    /** A reset invite for the active member [staffId], or a new-staff invite when it is null. */
    suspend fun createInvite(staffId: String?): StaffAnswer<StaffInvite> = answer {
        val created = api.createInvite(CreateInviteRequest(staffId))
        StaffInvite(created.code, Instant.parse(created.expiresAt))
    }

    /** Runs one call. Any failure becomes an error for the screen, never a crash, as in SessionRepository.signIn. */
    private suspend fun <T> answer(call: suspend () -> T): StaffAnswer<T> = try {
        StaffAnswer.Done(call())
    } catch (e: HttpException) {
        StaffAnswer.Refused(if (e.code() == HTTP_CONFLICT) StaffError.MemberInactive else StaffError.Failed)
    } catch (_: IOException) {
        StaffAnswer.Refused(StaffError.NoConnection)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        StaffAnswer.Refused(StaffError.Failed)
    }

    private companion object {
        const val HTTP_NO_CONTENT = 204
        const val HTTP_CONFLICT = 409
    }
}
