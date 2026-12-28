package app.beverageinventory.data.staff

import app.beverageinventory.data.session.SessionFakes
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.junit.Test
import retrofit2.Response

/** The staff management against a fake server: what each answer means to the manager. */
@OptIn(ExperimentalCoroutinesApi::class)
class StaffRepositoryTest {

    private val api = FakeStaffApi()
    private val staff = StaffRepository(api)
    private val bruno = FakeStaffApi.bruno

    @Test
    fun theListHasEveryMemberInTheOrderOfTheServer() = runTest {
        api.listed = { listOf(FakeStaffApi.carla, bruno) }

        assertThat(staff.list()).isEqualTo(
            StaffAnswer.Done(
                listOf(
                    StaffMember(FakeStaffApi.carla.id, "Carla Dias", "carla.dias", active = false),
                    StaffMember(bruno.id, "Bruno Lima", "bruno.lima", active = true),
                ),
            ),
        )
    }

    @Test
    fun theFailuresOfTheList() = runTest {
        assertThat(listError { throw IOException("offline") }).isEqualTo(StaffError.NoConnection)
        assertThat(listError { throw SessionFakes.httpError(403) }).isEqualTo(StaffError.Failed)
        // A captive portal answers with its own page.
        assertThat(listError { throw SerializationException("not JSON") }).isEqualTo(StaffError.Failed)
    }

    @Test
    fun aDeactivationNamesTheMember() = runTest {
        api.deactivated = { SessionFakes.noContent() }

        assertThat(staff.deactivate(bruno.id)).isNull()

        assertThat(api.deactivations).containsExactly(bruno.id)
    }

    /** A captive portal answers 200 with its own page: the member is still active. */
    @Test
    fun theFailuresOfADeactivation() = runTest {
        assertThat(deactivationError { throw IOException("offline") }).isEqualTo(StaffError.NoConnection)
        assertThat(deactivationError { SessionFakes.refusal(404) }).isEqualTo(StaffError.Failed)
        assertThat(deactivationError { Response.success(200, Unit) }).isEqualTo(StaffError.Failed)
    }

    /** The manager confirmed it, so leaving the screen must not take it back unnoticed. */
    @Test
    fun aDeactivationSurvivesLeavingTheScreen() = runTest {
        val answered = CompletableDeferred<Unit>()
        var done = false
        api.deactivated = {
            answered.await()
            done = true
            SessionFakes.noContent()
        }
        val screen = launch { staff.deactivate(bruno.id) }
        runCurrent()

        screen.cancel()
        answered.complete(Unit)

        screen.join()
        assertThat(done).isTrue()
    }

    @Test
    fun anInviteHasItsCodeAndItsExpiry() = runTest {
        api.invited = { FakeStaffApi.invite }
        val invite = StaffAnswer.Done(StaffInvite(FakeStaffApi.CODE, Instant.parse("2026-03-17T12:00:00Z")))

        assertThat(staff.createInvite(staffId = null)).isEqualTo(invite)
        assertThat(staff.createInvite(bruno.id)).isEqualTo(invite)

        assertThat(api.invites).containsExactly(CreateInviteRequest(), CreateInviteRequest(bruno.id))
    }

    @Test
    fun theFailuresOfAnInvite() = runTest {
        assertThat(inviteError { throw IOException("offline") }).isEqualTo(StaffError.NoConnection)
        assertThat(inviteError { throw SessionFakes.httpError(409) }).isEqualTo(StaffError.MemberInactive)
        assertThat(inviteError { throw SessionFakes.httpError(404) }).isEqualTo(StaffError.Failed)
        assertThat(inviteError { FakeStaffApi.invite.copy(expiresAt = "soon") }).isEqualTo(StaffError.Failed)
    }

    @Test
    fun theTypesLeaveTheCodeAndThePersonalDataOutOfTheirText() {
        val texts = listOf(
            bruno,
            StaffMember(bruno.id, bruno.name, bruno.username, active = true),
            FakeStaffApi.invite,
            StaffInvite(FakeStaffApi.CODE, Instant.EPOCH),
        ).map { it.toString() }

        val leaks = listOf(bruno.name, bruno.username, FakeStaffApi.CODE)
        assertThat(texts.any { text -> leaks.any { it in text } }).isFalse()
    }

    private suspend fun listError(answer: suspend () -> List<StaffResponse>): StaffError? {
        api.listed = answer
        return (staff.list() as? StaffAnswer.Refused)?.error
    }

    private suspend fun deactivationError(answer: suspend () -> Response<Unit>): StaffError? {
        api.deactivated = answer
        return staff.deactivate(bruno.id)
    }

    private suspend fun inviteError(answer: suspend () -> CreatedInviteResponse): StaffError? {
        api.invited = answer
        return (staff.createInvite(bruno.id) as? StaffAnswer.Refused)?.error
    }
}
