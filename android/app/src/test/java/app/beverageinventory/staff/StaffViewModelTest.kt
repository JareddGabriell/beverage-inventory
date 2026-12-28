package app.beverageinventory.staff

import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.staff.CreateInviteRequest
import app.beverageinventory.data.staff.CreatedInviteResponse
import app.beverageinventory.data.staff.FakeStaffApi
import app.beverageinventory.data.staff.StaffError
import app.beverageinventory.data.staff.StaffMember
import app.beverageinventory.data.staff.StaffRepository
import app.beverageinventory.data.staff.StaffResponse
import app.beverageinventory.testing.MainDispatcherRule
import app.beverageinventory.testing.MovableClock
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

/** The staff management of the manager, against a fake server (#68). */
class StaffViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val api = FakeStaffApi().apply { listed = { listOf(FakeStaffApi.bruno, FakeStaffApi.carla) } }

    @Test
    fun theListIsAskedOnceTheScreenOpens() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.listed = {
            answered.await()
            listOf(FakeStaffApi.bruno, FakeStaffApi.carla)
        }

        viewModel().uiState.test {
            assertThat(awaitItem()).isEqualTo(StaffUiState(members = null, busy = true))
            answered.complete(Unit)
            assertThat(awaitItem()).isEqualTo(StaffUiState(members = listOf(bruno, carla)))
        }
    }

    @Test
    fun withoutAConnectionTheScreenSaysSoAndARetryReadsTheList() = runTest {
        api.listed = { throw IOException("offline") }
        val viewModel = viewModel()
        assertThat(viewModel.uiState.value).isEqualTo(StaffUiState(error = StaffError.NoConnection))
        val answered = CompletableDeferred<List<StaffResponse>>()
        api.listed = { answered.await() }

        viewModel.uiState.test {
            skipItems(1)
            viewModel.onRetry()
            assertThat(awaitItem()).isEqualTo(StaffUiState(busy = true))
            answered.complete(listOf(FakeStaffApi.bruno))
            assertThat(awaitItem()).isEqualTo(StaffUiState(members = listOf(bruno)))
        }
    }

    @Test
    fun aDeactivationWaitsForItsConfirmation() = runTest {
        val viewModel = viewModel()

        viewModel.onDeactivate(bruno)

        assertThat(viewModel.uiState.value).isEqualTo(loaded.copy(toDeactivate = bruno))
        assertThat(api.deactivations).isEmpty()

        viewModel.onDismissDeactivation()

        assertThat(viewModel.uiState.value).isEqualTo(loaded)
        assertThat(api.deactivations).isEmpty()
    }

    @Test
    fun aConfirmedDeactivationMarksTheMemberInactive() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.deactivated = {
            answered.await()
            SessionFakes.noContent()
        }
        val viewModel = viewModel()

        viewModel.uiState.test {
            skipItems(1)
            viewModel.onDeactivate(bruno)
            skipItems(1)
            viewModel.onConfirmDeactivation()
            assertThat(awaitItem()).isEqualTo(loaded.copy(busy = true))
            answered.complete(Unit)
            assertThat(awaitItem()).isEqualTo(StaffUiState(members = listOf(bruno.copy(active = false), carla)))
        }
        assertThat(api.deactivations).containsExactly(bruno.id)
    }

    @Test
    fun aFailedDeactivationKeepsTheMemberActiveAndSaysWhy() = runTest {
        val viewModel = viewModel()

        viewModel.onDeactivate(bruno)
        viewModel.onConfirmDeactivation()

        assertThat(viewModel.uiState.value).isEqualTo(loaded.copy(error = StaffError.NoConnection))
    }

    /** The expiry is a moment on the server; the manager reads it on the clock of the phone. */
    @Test
    fun aNewStaffInviteShowsItsCodeAndItsExpiry() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.invited = {
            answered.await()
            FakeStaffApi.invite
        }
        val viewModel = viewModel()

        viewModel.uiState.test {
            skipItems(1)
            viewModel.onInvite(member = null)
            assertThat(awaitItem()).isEqualTo(loaded.copy(busy = true))
            answered.complete(Unit)
            assertThat(awaitItem()).isEqualTo(loaded.copy(invite = InviteToShare(FakeStaffApi.CODE, "17/03/2026 09:00")))
        }
        assertThat(api.invites).containsExactly(CreateInviteRequest())
    }

    @Test
    fun aResetInviteIsForItsMember() = runTest {
        api.invited = { FakeStaffApi.invite }
        val viewModel = viewModel()

        viewModel.onInvite(bruno)

        assertThat(viewModel.uiState.value.invite)
            .isEqualTo(InviteToShare(FakeStaffApi.CODE, "17/03/2026 09:00", member = bruno))
        assertThat(api.invites).containsExactly(CreateInviteRequest(bruno.id))
    }

    @Test
    fun aClosedInviteLeavesNoCodeBehind() = runTest {
        api.invited = { FakeStaffApi.invite }
        val viewModel = viewModel().apply { onInvite(member = null) }

        viewModel.onCloseInvite()

        assertThat(viewModel.uiState.value).isEqualTo(loaded)
    }

    @Test
    fun aFailedInviteSaysWhy() = runTest {
        val viewModel = viewModel()

        viewModel.onInvite(member = null)

        assertThat(viewModel.uiState.value).isEqualTo(loaded.copy(error = StaffError.NoConnection))
    }

    /** The manager can be signed in on two phones: the other one deactivated the member. */
    @Test
    fun aMemberDeactivatedElsewhereGetsNoInviteAndShowsAsInactive() = runTest {
        api.invited = { throw SessionFakes.httpError(409) }
        val viewModel = viewModel()

        viewModel.onInvite(bruno)

        assertThat(viewModel.uiState.value).isEqualTo(
            StaffUiState(members = listOf(bruno.copy(active = false), carla), error = StaffError.MemberInactive),
        )
    }

    /** A double tap would create two invites, and the second reset would replace the first. */
    @Test
    fun whileARequestIsOnItsWayNoOtherIsSent() = runTest {
        val answered = CompletableDeferred<CreatedInviteResponse>()
        api.invited = { answered.await() }
        val viewModel = viewModel()
        viewModel.onInvite(member = null)

        viewModel.onInvite(member = null)
        viewModel.onDeactivate(bruno)
        viewModel.onRetry()

        assertThat(viewModel.uiState.value).isEqualTo(loaded.copy(busy = true))
        assertThat(api.invites).containsExactly(CreateInviteRequest())
        assertThat(api.lists).isEqualTo(1)
    }

    /** The manager shares an invite in another app, and the new member is there on the way back. */
    @Test
    fun comingBackToTheScreenReadsTheListAgainAndKeepsTheInvite() = runTest {
        api.listed = { listOf(FakeStaffApi.carla) }
        api.invited = { FakeStaffApi.invite }
        val viewModel = viewModel().apply { onInvite(member = null) }
        val shared = viewModel.uiState.value
        api.listed = { listOf(FakeStaffApi.bruno, FakeStaffApi.carla) }

        viewModel.onResume()

        assertThat(viewModel.uiState.value).isEqualTo(shared.copy(members = listOf(bruno, carla)))
    }

    @Test
    fun aListThatCannotBeReadAgainStaysAsItWas() = runTest {
        val viewModel = viewModel()
        api.listed = { throw IOException("offline") }

        viewModel.onResume()

        assertThat(viewModel.uiState.value).isEqualTo(loaded)
        assertThat(api.lists).isEqualTo(2)
    }

    /** The list was read before the deactivation, so it would show the member as active again. */
    @Test
    fun aListReadBeforeADeactivationDoesNotUndoItOnTheScreen() = runTest {
        val viewModel = viewModel()
        val answered = CompletableDeferred<List<StaffResponse>>()
        api.listed = { answered.await() }
        api.deactivated = { SessionFakes.noContent() }
        viewModel.onResume()
        viewModel.onDeactivate(bruno)
        viewModel.onConfirmDeactivation()

        answered.complete(listOf(FakeStaffApi.bruno, FakeStaffApi.carla))

        assertThat(viewModel.uiState.value).isEqualTo(StaffUiState(members = listOf(bruno.copy(active = false), carla)))
        assertThat(api.lists).isEqualTo(2)
    }

    /** The first list is still on its way when the screen resumes for the first time. */
    @Test
    fun openingTheScreenReadsTheListOnce() = runTest {
        val answered = CompletableDeferred<List<StaffResponse>>()
        api.listed = { answered.await() }
        val viewModel = viewModel()

        viewModel.onResume()

        assertThat(api.lists).isEqualTo(1)
    }

    /** A second tap on the button lands before the invite covers it. */
    @Test
    fun anOpenInviteIsNotReplacedByAnother() = runTest {
        api.invited = { FakeStaffApi.invite }
        val viewModel = viewModel().apply { onInvite(member = null) }

        viewModel.onInvite(member = null)

        assertThat(api.invites).containsExactly(CreateInviteRequest())
    }

    @Test
    fun theNextRequestClearsTheLastError() = runTest {
        val viewModel = viewModel().apply { onInvite(member = null) }
        api.invited = { FakeStaffApi.invite }

        viewModel.onInvite(member = null)

        assertThat(viewModel.uiState.value.error).isNull()
    }

    @Test
    fun theStateLeavesTheCodeAndTheNamesOutOfItsText() {
        val text = loaded.copy(toDeactivate = bruno, invite = InviteToShare(FakeStaffApi.CODE, "17/03/2026 09:00", bruno)).toString()

        assertThat(listOf(FakeStaffApi.CODE, bruno.name, bruno.username).any { it in text }).isFalse()
    }

    private fun viewModel() =
        StaffViewModel(StaffRepository(api), MovableClock(SessionFakes.NOW, ZoneId.of("America/Sao_Paulo")))

    private companion object {
        val bruno = with(FakeStaffApi.bruno) { StaffMember(id, name, username, active) }
        val carla = with(FakeStaffApi.carla) { StaffMember(id, name, username, active) }
        val loaded = StaffUiState(members = listOf(bruno, carla))
    }
}
