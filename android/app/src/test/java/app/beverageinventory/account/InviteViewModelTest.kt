package app.beverageinventory.account

import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.Invite
import app.beverageinventory.data.session.InviteCheckResponse
import app.beverageinventory.data.session.InviteCodeRequest
import app.beverageinventory.data.session.RedeemInviteRequest
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.TokenResponse
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasLength
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** "Tenho um convite": the code first, then the account of a new-staff invite or the new password of a reset. */
class InviteViewModelTest : AccountTestBase() {

    @Test
    fun theCodeStepNeedsAWholeCode() {
        val typed = InviteUiState(code = CODE)

        assertThat(typed.canSubmit).isTrue()
        assertThat(typed.copy(code = CODE.dropLast(1)).canSubmit).isFalse()
        assertThat(typed.copy(submitting = true).canSubmit).isFalse()
    }

    @Test
    fun theNewStaffStepNeedsANameAUsernameAndAValidPassword() {
        val full = InviteUiState(code = CODE, invite = Invite.NewStaff, name = "Ana", username = "ana", password = password)

        assertThat(full.canSubmit).isTrue()
        assertThat(full.copy(name = " ").canSubmit).isFalse()
        assertThat(full.copy(username = " ").canSubmit).isFalse()
        assertThat(full.copy(password = password.take(7)).canSubmit).isFalse()
        assertThat(full.copy(submitting = true).canSubmit).isFalse()
    }

    @Test
    fun theResetStepNeedsOnlyAValidPassword() {
        val full = InviteUiState(code = CODE, invite = Invite.Reset("ana"), password = password)

        assertThat(full.canSubmit).isTrue()
        assertThat(full.copy(password = password.take(7)).canSubmit).isFalse()
    }

    @Test
    fun aCodeIsKeptAsTheServerReadsIt() = runTest {
        val viewModel = InviteViewModel(accounts())

        viewModel.onCodeChange("abcd-efgh-ijkl")

        assertThat(viewModel.uiState.value.code).isEqualTo(CODE)
    }

    @Test
    fun anIncompleteCodeCallsNoServer() = runTest {
        InviteViewModel(accounts()).apply { onCodeChange("ABCD") }.onSubmit()

        assertThat(api.inviteChecks).isEmpty()
    }

    @Test
    fun aNewStaffCodeAsksForTheAccount() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.checked = {
            answered.await()
            InviteCheckResponse("new-staff")
        }
        val viewModel = InviteViewModel(accounts()).apply { onCodeChange(CODE) }

        viewModel.uiState.test {
            val typed = awaitItem()
            viewModel.onSubmit()
            assertThat(awaitItem()).isEqualTo(typed.copy(submitting = true))
            answered.complete(Unit)
            assertThat(awaitItem()).isEqualTo(typed.copy(invite = Invite.NewStaff))
        }
        assertThat(api.inviteChecks).containsExactly(InviteCodeRequest(CODE))
    }

    @Test
    fun aResetCodeAsksForTheNewPassword() = runTest {
        api.checked = { InviteCheckResponse("reset", "ana") }
        val viewModel = InviteViewModel(accounts()).apply { onCodeChange(CODE) }

        viewModel.onSubmit()

        assertThat(viewModel.uiState.value.invite).isEqualTo(Invite.Reset("ana"))
    }

    @Test
    fun eachRefusalOfTheCodeShowsItsError() = runTest {
        assertThat(checkErrorAfter { throw SessionFakes.httpError(400) }).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(checkErrorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
        assertThat(checkErrorAfter { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aNewStaffRedeemCreatesTheAccountAndSignsIn() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.confirm = {
            answered.await()
            SessionFakes.tokenResponse(role = "staff")
        }
        val sessions = sessions()
        val viewModel = newStaffForm(AccountRepository(api, sessions))

        viewModel.uiState.test {
            val typed = awaitItem()
            viewModel.onSubmit()
            assertThat(awaitItem()).isEqualTo(typed.copy(submitting = true))
            answered.complete(Unit)
            // Neither the code nor the password stays in memory once it served.
            assertThat(awaitItem()).isEqualTo(InviteUiState())
        }
        val sent = api.inviteRedeems.single()
        assertThat(sent).isEqualTo(RedeemInviteRequest(CODE, password, sent.id, "Ana Souza", "ana"))
        assertThat(UUID.fromString(sent.id).toString()).isEqualTo(sent.id)
        assertThat(sessions.session.first()).isNotNull()
    }

    @Test
    fun aResetRedeemSetsThePasswordAndSignsIn() = runTest {
        api.confirm = { SessionFakes.tokenResponse(role = "staff") }
        val sessions = sessions()
        val viewModel = resetForm(AccountRepository(api, sessions))

        viewModel.onSubmit()

        assertThat(viewModel.uiState.first { !it.submitting }).isEqualTo(InviteUiState())
        assertThat(api.inviteRedeems).containsExactly(RedeemInviteRequest(CODE, password))
        assertThat(sessions.session.first()).isNotNull()
    }

    @Test
    fun eachRefusalOfTheRedeemShowsItsError() = runTest {
        assertThat(redeemErrorAfter { throw SessionFakes.httpError(400) }).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(redeemErrorAfter { throw SessionFakes.httpError(409) }).isEqualTo(AccountError.UsernameTaken)
        assertThat(redeemErrorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
        assertThat(redeemErrorAfter { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
    }

    /** The server keeps the invite when the username is taken: the retry is the same account, with another username. */
    @Test
    fun aRetryAfterATakenUsernameKeepsTheAccountId() = runTest {
        api.confirm = { throw SessionFakes.httpError(409) }
        val viewModel = newStaffForm(accounts())
        viewModel.onSubmit()
        api.confirm = { SessionFakes.tokenResponse() }

        viewModel.onUsernameChange("ana.souza")
        viewModel.onSubmit()

        val (taken, retry) = api.inviteRedeems
        assertThat(retry).isEqualTo(taken.copy(username = "ana.souza"))
        assertThat(viewModel.uiState.value.error).isNull()
    }

    /**
     * A redeem can succeed on the server and lose its answer. The next code
     * the staff member enters must not reuse the id of that account.
     */
    @Test
    fun anotherCodeGetsAnotherAccountId() = runTest {
        api.confirm = { throw IOException("offline") }
        val viewModel = newStaffForm(accounts())
        viewModel.onSubmit()

        viewModel.onBackToCode()
        viewModel.onSubmit()
        viewModel.onNameChange("Ana Souza")
        viewModel.onUsernameChange("ana")
        viewModel.onPasswordChange(password)
        viewModel.onSubmit()

        val (first, second) = api.inviteRedeems
        assertThat(second.id == first.id).isFalse()
    }

    @Test
    fun theCodeCannotChangeWhileItIsChecked() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.checked = {
            answered.await()
            InviteCheckResponse("new-staff")
        }
        val viewModel = InviteViewModel(accounts()).apply { onCodeChange(CODE) }
        viewModel.onSubmit()

        viewModel.onCodeChange("ABCD")
        answered.complete(Unit)

        assertThat(viewModel.uiState.value.code).isEqualTo(CODE)
        assertThat(viewModel.uiState.value.invite).isEqualTo(Invite.NewStaff)
    }

    /** Leaving the step while the redeem is sent would show its answer on the code step. */
    @Test
    fun theSecondStepCannotBeLeftWhileItsRedeemIsSent() = runTest {
        val answered = CompletableDeferred<Unit>()
        val viewModel = newStaffForm(accounts())
        api.confirm = {
            answered.await()
            throw SessionFakes.httpError(409)
        }
        viewModel.onSubmit()

        viewModel.onBackToCode()
        answered.complete(Unit)

        assertThat(viewModel.uiState.value.invite).isEqualTo(Invite.NewStaff)
        assertThat(viewModel.uiState.value.error).isEqualTo(AccountError.UsernameTaken)
    }

    @Test
    fun goingBackToTheCodeKeepsItAndDropsTheRest() = runTest {
        val viewModel = newStaffForm(accounts())
        api.confirm = { throw SessionFakes.httpError(400) }
        viewModel.onSubmit()

        viewModel.onBackToCode()

        assertThat(viewModel.uiState.value).isEqualTo(InviteUiState(code = CODE))
    }

    /** The server takes at most 100 characters in each. */
    @Test
    fun theNameAndTheUsernameStopAt100Characters() = runTest {
        val viewModel = newStaffForm(accounts())

        viewModel.onNameChange("a".repeat(101))
        viewModel.onUsernameChange("b".repeat(101))

        assertThat(viewModel.uiState.value.name).hasLength(100)
        assertThat(viewModel.uiState.value.username).hasLength(100)
    }

    @Test
    fun theStateLeavesTheCodeThePasswordAndThePersonalDataOutOfItsText() {
        val text = InviteUiState(CODE, Invite.Reset("ana.souza"), "Ana Souza", "ana.souza", password).toString()

        assertThat(listOf(CODE, password, "Ana Souza", "ana.souza").any { it in text }).isFalse()
    }

    private fun TestScope.checkErrorAfter(answer: suspend () -> InviteCheckResponse): AccountError? {
        api.checked = answer
        val viewModel = InviteViewModel(accounts()).apply { onCodeChange(CODE) }
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.invite).isNull()
        assertThat(state.code).isEqualTo(CODE)
        return state.error
    }

    private fun TestScope.redeemErrorAfter(answer: suspend () -> TokenResponse): AccountError? {
        val viewModel = newStaffForm(accounts())
        api.confirm = answer
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.invite).isEqualTo(Invite.NewStaff)
        assertThat(state.password).isEqualTo(password)
        return state.error
    }

    /** A view model past the check of a new-staff code, with the account typed. */
    private fun newStaffForm(accounts: AccountRepository): InviteViewModel {
        api.checked = { InviteCheckResponse("new-staff") }
        return InviteViewModel(accounts).apply {
            onCodeChange(CODE)
            onSubmit()
            onNameChange("Ana Souza")
            onUsernameChange("ana")
            onPasswordChange(password)
        }
    }

    private fun resetForm(accounts: AccountRepository): InviteViewModel {
        api.checked = { InviteCheckResponse("reset", "ana") }
        return InviteViewModel(accounts).apply {
            onCodeChange(CODE)
            onSubmit()
            onPasswordChange(password)
        }
    }

    private companion object {
        /** An invented invite code. */
        const val CODE = "ABCDEFGHIJKL"
    }
}
