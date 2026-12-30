package app.beverageinventory.data.session

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import java.io.IOException
import java.time.Duration
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Response

/** The manager sign-up and the password reset against a fake server, with a real DataStore file. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val api = FakeAuthApi()
    private val password = SessionFakes.secret()
    private val manager = NewManager("id-1", "ana@example.com", "ana", password)

    @Test
    fun aSignUpStartSendsTheAccount() = runTest {
        api.start = { SessionFakes.noContent() }

        assertThat(accounts().startSignUp(manager, "ABCD-EFGH")).isNull()

        assertThat(api.signUpStarts).containsExactly(
            SignUpStartRequest("id-1", "ABCD-EFGH", "ana@example.com", "ana", password),
        )
    }

    @Test
    fun everyFieldButThePasswordIsSentWithoutSurroundingSpaces() = runTest {
        api.start = { SessionFakes.noContent() }
        val typed = NewManager("id-1", " ana@example.com ", " ana ", " $password ")

        accounts().startSignUp(typed, " ABCD ")
        accounts().startPasswordReset(" ana@example.com ")

        assertThat(api.signUpStarts).containsExactly(
            SignUpStartRequest("id-1", "ABCD", "ana@example.com", "ana", " $password "),
        )
        assertThat(api.resetStarts).containsExactly(PasswordResetStartRequest("ana@example.com"))
    }

    @Test
    fun theRefusalsOfASignUpStart() = runTest {
        assertThat(signUpStartError(403)).isEqualTo(AccountError.WrongInstallCode)
        assertThat(signUpStartError(409)).isEqualTo(AccountError.SignUpClosed)
        assertThat(signUpStartError(429, "900")).isEqualTo(AccountError.Locked(Duration.ofMinutes(15)))
        assertThat(signUpStartError(429)).isEqualTo(AccountError.Locked(null))
        assertThat(signUpStartError(400)).isEqualTo(AccountError.InvalidData)
        assertThat(signUpStartError(500)).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aSignUpConfirmationSignsTheManagerIn() = runTest {
        val response = SessionFakes.tokenResponse(role = "manager")
        api.confirm = { response }
        val sessions = sessions()

        assertThat(AccountRepository(api, sessions).confirmSignUp("id-1", "012345")).isNull()

        assertThat(api.signUpConfirms).containsExactly(SignUpConfirmRequest("id-1", "012345"))
        assertThat(sessions.session.first()?.accessToken).isEqualTo(response.accessToken)
    }

    @Test
    fun theRefusalsOfASignUpConfirmation() = runTest {
        assertThat(signUpConfirmError(400)).isEqualTo(AccountError.WrongCode)
        assertThat(signUpConfirmError(410)).isEqualTo(AccountError.ExpiredCode)
        assertThat(signUpConfirmError(429)).isEqualTo(AccountError.CodeLocked)
        assertThat(signUpConfirmError(409)).isEqualTo(AccountError.SignUpClosed)
        assertThat(signUpConfirmError(500)).isEqualTo(AccountError.Failed)
    }

    @Test
    fun theRefusalsOfAPasswordResetStart() = runTest {
        api.start = { SessionFakes.refusal(400) }
        assertThat(accounts().startPasswordReset("ana")).isEqualTo(AccountError.InvalidData)

        api.start = { SessionFakes.refusal(500) }
        assertThat(accounts().startPasswordReset("ana@example.com")).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aPasswordResetConfirmationSignsTheManagerIn() = runTest {
        val response = SessionFakes.tokenResponse(role = "manager")
        api.confirm = { response }
        val sessions = sessions()

        assertThat(AccountRepository(api, sessions).confirmPasswordReset("ana@example.com", "012345", password)).isNull()

        assertThat(api.resetConfirms).containsExactly(PasswordResetConfirmRequest("ana@example.com", "012345", password))
        assertThat(sessions.session.first()?.accessToken).isEqualTo(response.accessToken)
    }

    /** The server answers every refused reset code alike, so the app cannot say more. */
    @Test
    fun aRefusedPasswordResetCode() = runTest {
        api.confirm = { throw SessionFakes.httpError(400) }

        assertThat(accounts().confirmPasswordReset("ana@example.com", "012345", password))
            .isEqualTo(AccountError.RefusedResetCode)
    }

    @Test
    fun anUnreachableServerIsNoConnectionInEveryStep() = runTest {
        api.start = { throw IOException("offline") }
        api.confirm = { throw IOException("offline") }

        assertThat(everyStep()).containsExactly(*Array(6) { AccountError.NoConnection })
    }

    /** A captive portal answers 200 with its own page: no code was sent. */
    @Test
    fun anAnswerThatIsNotTheServersFailsInEveryStep() = runTest {
        api.start = { Response.success(200, Unit) }
        api.confirm = { throw SerializationException("not JSON") }

        assertThat(everyStep()).containsExactly(*Array(6) { AccountError.Failed })
    }

    @Test
    fun aSessionThatCannotBeStoredFails() = runTest {
        api.confirm = { SessionFakes.tokenResponse() }
        val sessions = SessionRepository(api, UnreadableStore(), SessionFakes.clock)

        assertThat(AccountRepository(api, sessions).confirmSignUp("id-1", "012345")).isEqualTo(AccountError.Failed)
    }

    /** The server already created the session, so leaving the screen must not lose it. */
    @Test
    fun aConfirmationSurvivesLeavingTheScreen() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.confirm = {
            answered.await()
            SessionFakes.tokenResponse()
        }
        val steps = listOf<suspend (AccountRepository) -> AccountError?>(
            { it.confirmSignUp("id-1", "012345") },
            { it.confirmPasswordReset("ana@example.com", "012345", password) },
            { it.confirmStaffSignUp("id-1", "012345") },
        )
        val stored = steps.map { step ->
            val sessions = sessions()
            val screen = launch { step(AccountRepository(api, sessions)) }
            runCurrent()
            screen.cancel()
            screen to sessions
        }

        answered.complete(Unit)

        stored.forEach { (screen, sessions) ->
            screen.join()
            assertThat(sessions.session.first()).isNotNull()
        }
    }

    @Test
    fun aCheckedInviteSaysWhatItIsFor() = runTest {
        api.checked = { InviteCheckResponse("new-staff", null) }
        assertThat(accounts().checkInvite("ABCDEFGHIJKL")).isEqualTo(InviteCheck.Valid(Invite.NewStaff))

        api.checked = { InviteCheckResponse("reset", "ana") }
        assertThat(accounts().checkInvite("ABCDEFGHIJKL")).isEqualTo(InviteCheck.Valid(Invite.Reset("ana")))

        assertThat(api.inviteChecks).containsExactly(InviteCodeRequest("ABCDEFGHIJKL"), InviteCodeRequest("ABCDEFGHIJKL"))
    }

    /** The server answers a wrong, expired, used or over-limit code alike, so the app cannot say more. */
    @Test
    fun theRefusalsOfAnInviteCheck() = runTest {
        assertThat(inviteCheckError { throw SessionFakes.httpError(400) }).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(inviteCheckError { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
        assertThat(inviteCheckError { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
        assertThat(inviteCheckError { throw SerializationException("not JSON") }).isEqualTo(AccountError.Failed)
    }

    /** A kind this build does not know, from a newer server, or a reset without its username. */
    @Test
    fun anInviteThisBuildCannotRedeemFails() = runTest {
        assertThat(inviteCheckError { InviteCheckResponse("manager", null) }).isEqualTo(AccountError.Failed)
        assertThat(inviteCheckError { InviteCheckResponse("reset", null) }).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aStaffSignUpSendsTheAccountAndCreatesNoSession() = runTest {
        api.start = { SessionFakes.noContent() }
        val sessions = sessions()

        val error = AccountRepository(api, sessions).startStaffSignUp(
            NewStaffAccount("id-1", " ana@example.com ", " ana ", password),
            inviteCode = "ABCDEFGHIJKL",
        )

        assertThat(error).isNull()
        assertThat(api.staffSignUpStarts)
            .containsExactly(StaffSignUpRequest("ABCDEFGHIJKL", "id-1", "ana", "ana@example.com", password))
        assertThat(sessions.session.first()).isNull()
    }

    /** Both a refused invite and a malformed field are a 400, and both taken fields a 409: the body tells. */
    @Test
    fun theRefusalsOfAStaffSignUpStart() = runTest {
        assertThat(staffStartError(400)).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(staffStartError(400, SessionFakes.problemNaming("email"))).isEqualTo(AccountError.InvalidData)
        assertThat(staffStartError(409, SessionFakes.problemNaming("username"))).isEqualTo(AccountError.UsernameTaken)
        assertThat(staffStartError(409, SessionFakes.problemNaming("email"))).isEqualTo(AccountError.EmailTaken)
        assertThat(staffStartError(429)).isEqualTo(AccountError.InviteEmailsUsedUp)
        assertThat(staffStartError(500)).isEqualTo(AccountError.Failed)
        api.start = { throw IOException("offline") }
        assertThat(startStaff()).isEqualTo(AccountError.NoConnection)
    }

    /** A proxy in the way can answer with its own page. */
    @Test
    fun aRefusalWhoseBodyIsNotAProblemStillHasAnError() = runTest {
        assertThat(staffStartError(400, "<html>")).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(staffStartError(409, "<html>")).isEqualTo(AccountError.Failed)
    }

    @Test
    fun theStaffConfirmationSignsIn() = runTest {
        val response = SessionFakes.tokenResponse(role = "staff")
        api.confirm = { response }
        val sessions = sessions()

        assertThat(AccountRepository(api, sessions).confirmStaffSignUp("id-1", "012345")).isNull()

        assertThat(api.staffSignUpConfirms).containsExactly(SignUpConfirmRequest("id-1", "012345"))
        assertThat(sessions.session.first()?.accessToken).isEqualTo(response.accessToken)
    }

    /** Somebody else can take the username or the email between the two steps. */
    @Test
    fun theRefusalsOfAStaffConfirmation() = runTest {
        assertThat(staffConfirmError(400)).isEqualTo(AccountError.WrongCode)
        assertThat(staffConfirmError(410)).isEqualTo(AccountError.ExpiredCode)
        assertThat(staffConfirmError(429)).isEqualTo(AccountError.CodeLocked)
        assertThat(staffConfirmError(409, SessionFakes.problemNaming("username"))).isEqualTo(AccountError.AccountTaken)
        assertThat(staffConfirmError(409, SessionFakes.problemNaming("email"))).isEqualTo(AccountError.AccountTaken)
        assertThat(staffConfirmError(500)).isEqualTo(AccountError.Failed)
    }

    @Test
    fun aResetRedeemSendsOnlyTheCodeAndTheNewPassword() = runTest {
        api.confirm = { SessionFakes.tokenResponse() }
        val sessions = sessions()

        assertThat(AccountRepository(api, sessions).redeemInvite("ABCDEFGHIJKL", password)).isNull()

        assertThat(api.inviteRedeems).containsExactly(RedeemInviteRequest("ABCDEFGHIJKL", password))
        assertThat(sessions.session.first()).isNotNull()
    }

    @Test
    fun theRefusalsOfAnInviteRedeem() = runTest {
        assertThat(inviteRedeemError { throw SessionFakes.httpError(400) }).isEqualTo(AccountError.RefusedInviteCode)
        assertThat(inviteRedeemError { throw SessionFakes.httpError(500) }).isEqualTo(AccountError.Failed)
        assertThat(inviteRedeemError { throw IOException("offline") }).isEqualTo(AccountError.NoConnection)
    }

    /** The server used up the invite before the app got the answer, so leaving the screen must not lose the session. */
    @Test
    fun aRedeemSurvivesLeavingTheScreen() = runTest {
        val answered = CompletableDeferred<Unit>()
        api.confirm = {
            answered.await()
            SessionFakes.tokenResponse()
        }
        val sessions = sessions()
        val screen = launch { AccountRepository(api, sessions).redeemInvite("ABCDEFGHIJKL", password) }
        runCurrent()

        screen.cancel()
        answered.complete(Unit)

        screen.join()
        assertThat(sessions.session.first()).isNotNull()
    }

    @Test
    fun theInviteTypesLeaveTheUsernameOutOfTheirText() {
        val texts = listOf(
            Invite.Reset("ana").toString(),
            NewStaffAccount("id-1", "ana@example.com", "ana", password).toString(),
            StaffSignUpRequest("ABCDEFGHIJKL", "id-1", "ana", "ana@example.com", password).toString(),
        )

        texts.forEach { assertThat("ana" in it).isFalse() }
    }

    private suspend fun TestScope.inviteCheckError(answer: suspend () -> InviteCheckResponse): AccountError? {
        api.checked = answer
        return (accounts().checkInvite("ABCDEFGHIJKL") as? InviteCheck.Refused)?.error
    }

    private suspend fun TestScope.inviteRedeemError(answer: suspend () -> TokenResponse): AccountError? {
        api.confirm = answer
        return accounts().redeemInvite("ABCDEFGHIJKL", password)
    }

    private suspend fun TestScope.staffStartError(status: Int, body: String = "{}"): AccountError? {
        api.start = { SessionFakes.refusal(status, body = body) }
        return startStaff()
    }

    private suspend fun TestScope.startStaff(): AccountError? =
        accounts().startStaffSignUp(NewStaffAccount("id-1", "ana@example.com", "ana", password), "ABCDEFGHIJKL")

    private suspend fun TestScope.staffConfirmError(status: Int, body: String = "{}"): AccountError? {
        api.confirm = { throw SessionFakes.httpError(status, body = body) }
        return accounts().confirmStaffSignUp("id-1", "012345")
    }

    private suspend fun TestScope.everyStep(): List<AccountError?> {
        val accounts = accounts()
        return listOf(
            accounts.startSignUp(manager, "ABCD"),
            accounts.confirmSignUp("id-1", "012345"),
            accounts.startPasswordReset("ana@example.com"),
            accounts.confirmPasswordReset("ana@example.com", "012345", password),
            accounts.startStaffSignUp(NewStaffAccount("id-1", "ana@example.com", "ana", password), "ABCDEFGHIJKL"),
            accounts.confirmStaffSignUp("id-1", "012345"),
        )
    }

    private suspend fun TestScope.signUpStartError(status: Int, retryAfter: String? = null): AccountError? {
        api.start = { SessionFakes.refusal(status, retryAfter) }
        return accounts().startSignUp(manager, "ABCD")
    }

    private suspend fun TestScope.signUpConfirmError(status: Int): AccountError? {
        api.confirm = { throw SessionFakes.httpError(status) }
        return accounts().confirmSignUp("id-1", "012345")
    }

    private fun TestScope.accounts() = AccountRepository(api, sessions())

    // A file per repository: DataStore allows one active store on a file.
    private fun TestScope.sessions() =
        SessionRepository(api, SessionFakes.store(folder.newFolder().resolve("session.pb"), backgroundScope), SessionFakes.clock)
}
