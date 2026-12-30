package app.beverageinventory.account

import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.Invite
import app.beverageinventory.data.session.InviteCheckResponse
import app.beverageinventory.data.session.InviteCodeRequest
import app.beverageinventory.data.session.RedeemInviteRequest
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.StaffSignUpRequest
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
    fun theNewStaffStepNeedsAnEmailAUsernameAndAValidPassword() {
        val full = InviteUiState(CODE, Invite.NewStaff, "ana@example.com", "ana", password)

        assertThat(full.canSubmit).isTrue()
        assertThat(full.copy(email = " ").canSubmit).isFalse()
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
    fun aNewStaffAccountAsksForTheEmailCode() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.start = {
            answered.await()
            SessionFakes.noContent()
        }
        val viewModel = newStaffForm(accounts())

        viewModel.uiState.test {
            val typed = awaitItem()
            viewModel.onSubmit()
            assertThat(awaitItem()).isEqualTo(typed.copy(submitting = true))
            answered.complete(Unit)
            // The form stays filled, for another code or a mistyped email.
            val sent = awaitItem()
            val signUp = api.staffSignUpStarts.single()
            assertThat(sent).isEqualTo(typed.copy(sentCode = SentSignUpCode(signUp.id, "ana@example.com")))
        }
        val sent = api.staffSignUpStarts.single()
        assertThat(sent).isEqualTo(StaffSignUpRequest(CODE, sent.id, "ana", "ana@example.com", password))
        assertThat(UUID.fromString(sent.id).toString()).isEqualTo(sent.id)
        assertThat(api.inviteRedeems).isEmpty()
    }

    @Test
    fun theCodeScreenOpensOnceAndAnotherCodeKeepsTheAccountId() = runTest {
        api.start = { SessionFakes.noContent() }
        val viewModel = newStaffForm(accounts())
        viewModel.onSubmit()

        viewModel.onCodeScreenOpened()

        assertThat(viewModel.uiState.value.sentCode).isNull()
        viewModel.onSubmit()
        val (first, second) = api.staffSignUpStarts
        assertThat(second).isEqualTo(first)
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
        assertThat(redeemErrorAfter { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
        assertThat(redeemErrorAfter { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
    }

    @Test
    fun eachRefusalOfTheAccountShowsItsErrorAndKeepsTheForm() = runTest {
        assertThat(startErrorAfter(400)).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(startErrorAfter(400, SessionFakes.problemNaming("email"))).isEqualTo(AccountError.InvalidData)
        assertThat(startErrorAfter(409, SessionFakes.problemNaming("username"))).isEqualTo(AccountError.UsernameTaken)
        assertThat(startErrorAfter(409, SessionFakes.problemNaming("email"))).isEqualTo(AccountError.EmailTaken)
        assertThat(startErrorAfter(429)).isEqualTo(AccountError.InviteEmailsUsedUp)
    }

    /** The server keeps the invite when the username is taken: the retry is the same account, with another username. */
    @Test
    fun aRetryAfterATakenUsernameKeepsTheAccountId() = runTest {
        api.start = { SessionFakes.refusal(409, body = SessionFakes.problemNaming("username")) }
        val viewModel = newStaffForm(accounts())
        viewModel.onSubmit()
        api.start = { SessionFakes.noContent() }

        viewModel.onUsernameChange("ana.souza")
        viewModel.onSubmit()

        val (taken, retry) = api.staffSignUpStarts
        assertThat(retry).isEqualTo(taken.copy(username = "ana.souza"))
        assertThat(viewModel.uiState.value.error).isNull()
    }

    /**
     * A confirmation can succeed on the server and lose its answer. The next
     * invite the staff member enters must not reuse the id of that account.
     */
    @Test
    fun anotherInviteGetsAnotherAccountId() = runTest {
        api.start = { SessionFakes.noContent() }
        val viewModel = newStaffForm(accounts())
        viewModel.onSubmit()
        viewModel.onCodeScreenOpened()

        viewModel.onBackToCode()
        viewModel.onSubmit()
        viewModel.typeAccount()
        viewModel.onSubmit()

        val (first, second) = api.staffSignUpStarts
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

    /** A password manager saves what the form showed once the account exists. */
    @Test
    fun theAccountCannotChangeWhileItIsSent() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.start = {
            answered.await()
            SessionFakes.refusal(500)
        }
        val viewModel = newStaffForm(accounts())
        val typed = viewModel.uiState.value
        viewModel.onSubmit()

        viewModel.onEmailChange("bia@example.com")
        viewModel.onUsernameChange("bia")
        viewModel.onPasswordChange(SessionFakes.secret())
        answered.complete(Unit)

        assertThat(viewModel.uiState.value).isEqualTo(typed.copy(error = AccountError.Failed))
    }

    /** Leaving the step while the account is sent would show its answer on the code step. */
    @Test
    fun theSecondStepCannotBeLeftWhileItsAccountIsSent() = runTest {
        val answered = CompletableDeferred<Unit>()
        val viewModel = newStaffForm(accounts())
        api.start = {
            answered.await()
            SessionFakes.refusal(409, body = SessionFakes.problemNaming("username"))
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
        api.start = { SessionFakes.refusal(400) }
        viewModel.onSubmit()

        viewModel.onBackToCode()

        assertThat(viewModel.uiState.value).isEqualTo(InviteUiState(code = CODE))
    }

    /** The server takes at most 100 characters. */
    @Test
    fun theUsernameStopsAt100Characters() = runTest {
        val viewModel = newStaffForm(accounts())

        viewModel.onUsernameChange("b".repeat(101))

        assertThat(viewModel.uiState.value.username).hasLength(100)
    }

    @Test
    fun theStateLeavesTheCodeThePasswordAndThePersonalDataOutOfItsText() {
        val state = InviteUiState(
            CODE, Invite.Reset("ana.souza"), "ana@example.com", "ana.souza", password,
            sentCode = SentSignUpCode("id-1", "ana@example.com"),
        )

        assertThat(listOf(CODE, password, "ana").any { it in state.toString() }).isFalse()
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
        val viewModel = resetForm(accounts())
        api.confirm = answer
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state.submitting).isFalse()
        assertThat(state.invite).isEqualTo(Invite.Reset("ana"))
        assertThat(state.password).isEqualTo(password)
        return state.error
    }

    private fun TestScope.startErrorAfter(status: Int, body: String = "{}"): AccountError? {
        val viewModel = newStaffForm(accounts())
        val typed = viewModel.uiState.value
        api.start = { SessionFakes.refusal(status, body = body) }
        viewModel.onSubmit()
        val state = viewModel.uiState.value
        assertThat(state).isEqualTo(typed.copy(error = state.error))
        return state.error
    }

    /** A view model past the check of a new-staff code, with the account typed. */
    private fun newStaffForm(accounts: AccountRepository): InviteViewModel {
        api.checked = { InviteCheckResponse("new-staff") }
        return InviteViewModel(accounts).apply {
            onCodeChange(CODE)
            onSubmit()
            typeAccount()
        }
    }

    private fun InviteViewModel.typeAccount() {
        onEmailChange("ana@example.com")
        onUsernameChange("ana")
        onPasswordChange(password)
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
