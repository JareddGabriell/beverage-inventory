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

/** Whose sign-up the code confirms: each has its own endpoint. */
enum class SignUpAccount { Manager, Staff }

data class SignUpCodeUiState(
    val code: String = "",
    val submitting: Boolean = false,
    val error: AccountError? = null,
) {
    val canSubmit: Boolean get() = code.length == AccountRules.EMAIL_CODE_LENGTH && !submitting

    /** Leaves the code out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "SignUpCodeUiState(submitting=$submitting, error=$error)"
}

/**
 * The last step of a sign-up, the manager's or a staff member's: the code from
 * the email. The right code stores the session; the app root
 * (SessionViewModel) sees it and leaves the sign-up.
 */
@HiltViewModel(assistedFactory = SignUpCodeViewModel.Factory::class)
class SignUpCodeViewModel @AssistedInject constructor(
    @Assisted private val signUpId: String,
    @Assisted private val account: SignUpAccount,
    private val accounts: AccountRepository,
) : ViewModel() {
    private val state = MutableStateFlow(SignUpCodeUiState())
    val uiState: StateFlow<SignUpCodeUiState> = state.asStateFlow()

    fun onCodeChange(typed: String) = state.update { it.copy(code = AccountRules.emailCodeOf(typed)) }

    fun onSubmit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val error = when (account) {
                SignUpAccount.Manager -> accounts.confirmSignUp(signUpId, current.code)
                SignUpAccount.Staff -> accounts.confirmStaffSignUp(signUpId, current.code)
            }
            // The code works once: it does not stay after it served.
            state.update { if (error == null) SignUpCodeUiState() else it.copy(submitting = false, error = error) }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(signUpId: String, account: SignUpAccount): SignUpCodeViewModel
    }
}
