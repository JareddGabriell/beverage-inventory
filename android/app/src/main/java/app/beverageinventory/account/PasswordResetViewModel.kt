package app.beverageinventory.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PasswordResetUiState(
    val email: String = "",
    val submitting: Boolean = false,
    val error: AccountError? = null,
    /** The address the code was asked for, until the screen has moved on to the code. */
    val codeSentTo: String? = null,
) {
    val canSubmit: Boolean get() = email.isNotBlank() && !submitting

    /** Leaves the email out, so a log line cannot carry it (security.md). */
    override fun toString(): String =
        "PasswordResetUiState(submitting=$submitting, error=$error, codeSent=${codeSentTo != null})"
}

/** The first step of the manager's password reset: the email address to send the code to. */
@HiltViewModel
class PasswordResetViewModel @Inject constructor(private val accounts: AccountRepository) : ViewModel() {
    private val state = MutableStateFlow(PasswordResetUiState())
    val uiState: StateFlow<PasswordResetUiState> = state.asStateFlow()

    fun onEmailChange(email: String) = state.update { it.copy(email = email) }

    fun onSubmit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val error = accounts.startPasswordReset(current.email)
            state.update {
                val codeSentTo = if (error == null) current.email.trim() else null
                it.copy(submitting = false, error = error, codeSentTo = codeSentTo)
            }
        }
    }

    /** The code screen is open: coming back here must not open it again. */
    fun onCodeScreenOpened() = state.update { it.copy(codeSentTo = null) }
}
