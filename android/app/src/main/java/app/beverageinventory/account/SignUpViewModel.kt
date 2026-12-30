package app.beverageinventory.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.session.AccountError
import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.NewManager
import app.beverageinventory.domain.AccountRules
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The sign-up whose code was just sent, for the screen that asks for the code. */
data class SentSignUpCode(val signUpId: String, val email: String) {
    /** Leaves the email out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "SentSignUpCode(signUpId=$signUpId)"
}

data class SignUpUiState(
    val installCode: String = "",
    val email: String = "",
    val username: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: AccountError? = null,
    /** Set once the code is sent, until the screen has moved on to the code. */
    val sentCode: SentSignUpCode? = null,
) {
    val canSubmit: Boolean
        get() = listOf(installCode, email, username).all { it.isNotBlank() } &&
            AccountRules.isValidNewPassword(password) && !submitting

    /** Leaves the typed values out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "SignUpUiState(submitting=$submitting, error=$error, sentCode=$sentCode)"
}

/** The first step of the manager sign-up: the account. The server then emails a code. */
@HiltViewModel
class SignUpViewModel @Inject constructor(private val accounts: AccountRepository) : ViewModel() {
    // The app generates the manager's id (offline-sync.md). It stays the same
    // when the manager asks for another code.
    private val id = UUID.randomUUID().toString()

    private val state = MutableStateFlow(SignUpUiState())
    val uiState: StateFlow<SignUpUiState> = state.asStateFlow()

    fun onInstallCodeChange(installCode: String) = edit { it.copy(installCode = installCode) }

    fun onEmailChange(email: String) = edit { it.copy(email = email) }

    fun onUsernameChange(username: String) = edit { it.copy(username = username) }

    fun onPasswordChange(password: String) = edit { it.copy(password = password) }

    /** The form stays as sent until the answer: a password manager saves what it shows then. */
    private fun edit(change: (SignUpUiState) -> SignUpUiState) = state.update { if (it.submitting) it else change(it) }

    fun onSubmit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val error = accounts.startSignUp(
                NewManager(id, current.email, current.username, current.password),
                current.installCode,
            )
            state.update {
                val sentCode = if (error == null) SentSignUpCode(id, current.email.trim()) else null
                it.copy(submitting = false, error = error, sentCode = sentCode)
            }
        }
    }

    /** The code screen is open: coming back here must not open it again. */
    fun onCodeScreenOpened() = state.update { it.copy(sentCode = null) }
}
