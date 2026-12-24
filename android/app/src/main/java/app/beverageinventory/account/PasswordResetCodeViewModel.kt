package app.beverageinventory.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.domain.AccountRules
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PasswordResetCodeUiState(
    val code: String = "",
    val newPassword: String = "",
    val submitting: Boolean = false,
    val error: AccountError? = null,
) {
    val canSubmit: Boolean
        get() = code.length == AccountRules.EMAIL_CODE_LENGTH &&
            AccountRules.isValidNewPassword(newPassword) && !submitting

    /** Leaves the code and the password out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "PasswordResetCodeUiState(submitting=$submitting, error=$error)"
}

/**
 * The last step of the manager's password reset: the code from the email and
 * the new password. A success stores the session; the app root
 * (SessionViewModel) sees it and leaves the reset.
 */
@HiltViewModel(assistedFactory = PasswordResetCodeViewModel.Factory::class)
class PasswordResetCodeViewModel @AssistedInject constructor(
    @Assisted private val email: String,
    private val accounts: AccountRepository,
) : ViewModel() {
    private val state = MutableStateFlow(PasswordResetCodeUiState())
    val uiState: StateFlow<PasswordResetCodeUiState> = state.asStateFlow()

    fun onCodeChange(typed: String) = state.update { it.copy(code = AccountRules.emailCodeOf(typed)) }

    fun onNewPasswordChange(newPassword: String) = state.update { it.copy(newPassword = newPassword) }

    fun onSubmit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val error = accounts.confirmPasswordReset(email, current.code, current.newPassword)
            // Neither the code nor the password stays in memory once it served.
            state.update {
                if (error == null) PasswordResetCodeUiState() else it.copy(submitting = false, error = error)
            }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(email: String): PasswordResetCodeViewModel
    }
}
