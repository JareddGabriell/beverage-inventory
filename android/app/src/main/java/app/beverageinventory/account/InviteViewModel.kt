package app.beverageinventory.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.Invite
import app.beverageinventory.data.session.InviteCheck
import app.beverageinventory.data.session.NewStaffAccount
import app.beverageinventory.domain.AccountRules
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class InviteUiState(
    val code: String = "",
    /** Null while the code is asked; what the code is for once the server checked it. */
    val invite: Invite? = null,
    val name: String = "",
    val username: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: AccountError? = null,
) {
    val canSubmit: Boolean
        get() = !submitting && when (invite) {
            null -> code.length == AccountRules.INVITE_CODE_LENGTH
            Invite.NewStaff -> name.isNotBlank() && username.isNotBlank() && AccountRules.isValidNewPassword(password)
            is Invite.Reset -> AccountRules.isValidNewPassword(password)
        }

    /** Leaves the code, the password and the personal data out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "InviteUiState(invite=$invite, submitting=$submitting, error=$error)"
}

/**
 * "Tenho um convite": the code the manager shared, then, as the server says
 * the code is for, the account of a new staff member or the new password of
 * one who forgot it. The code stays in this ViewModel only, never in the back
 * stack, which Android saves. A redeem stores the session; the app root
 * (SessionViewModel) sees it and leaves the invite.
 */
@HiltViewModel
class InviteViewModel @Inject constructor(private val accounts: AccountRepository) : ViewModel() {
    // The app generates the new staff member's id (offline-sync.md), anew for
    // each checked code: a redeem may have created its account even when the
    // answer was lost, so another code must not reuse the id. It stays the
    // same when a taken username sends the staff member back to the form.
    private var id = newId()

    private val state = MutableStateFlow(InviteUiState())
    val uiState: StateFlow<InviteUiState> = state.asStateFlow()

    /** Ignored while the code is checked, so the answer belongs to the code shown. */
    fun onCodeChange(typed: String) =
        state.update { if (it.submitting) it else it.copy(code = AccountRules.inviteCodeOf(typed)) }

    fun onNameChange(name: String) = state.update { it.copy(name = name.take(AccountRules.NAME_MAX_LENGTH)) }

    fun onUsernameChange(username: String) =
        state.update { it.copy(username = username.take(AccountRules.NAME_MAX_LENGTH)) }

    fun onPasswordChange(password: String) = state.update { it.copy(password = password) }

    fun onSubmit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            if (current.invite == null) checkCode(current.code) else redeem(current, current.invite)
        }
    }

    /**
     * Back from the second step: the code stays, so that a mistyped one can be
     * fixed. Ignored while the redeem is sent, so its answer lands on its step.
     */
    fun onBackToCode() = state.update { if (it.submitting) it else InviteUiState(code = it.code) }

    private suspend fun checkCode(code: String) {
        when (val checked = accounts.checkInvite(code)) {
            is InviteCheck.Valid -> {
                id = newId()
                state.update { it.copy(submitting = false, invite = checked.invite) }
            }
            is InviteCheck.Refused -> state.update { it.copy(submitting = false, error = checked.error) }
        }
    }

    private suspend fun redeem(current: InviteUiState, invite: Invite) {
        val newStaff = if (invite == Invite.NewStaff) NewStaffAccount(id, current.name, current.username) else null
        val error = accounts.redeemInvite(current.code, current.password, newStaff)
        // Neither the code nor the password stays in memory once it served.
        state.update { if (error == null) InviteUiState() else it.copy(submitting = false, error = error) }
    }

    private fun newId() = UUID.randomUUID().toString()
}
