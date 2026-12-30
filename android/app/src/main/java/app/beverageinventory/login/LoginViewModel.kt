package app.beverageinventory.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.data.session.SignInResult
import app.beverageinventory.data.session.roundedUpToMinutes
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why the last login attempt failed, as the screen tells it. */
sealed interface LoginError {
    data object WrongCredentials : LoginError

    /** Locked after too many attempts; [minutes] is null when the server did not say for how long. */
    data class Locked(val minutes: Long?) : LoginError

    data object NoConnection : LoginError

    data object Failed : LoginError
}

data class LoginUiState(
    val username: String = "",
    val password: String = "",
    val submitting: Boolean = false,
    val error: LoginError? = null,
) {
    val canSubmit: Boolean get() = username.isNotBlank() && password.isNotEmpty() && !submitting

    /** Leaves the password out, so a log line cannot carry it (security.md). */
    override fun toString(): String =
        "LoginUiState(username.length=${username.length}, submitting=$submitting, error=$error)"
}

/**
 * The login screen. A successful login stores the session; the app root
 * (SessionViewModel) sees it and leaves the login.
 */
@HiltViewModel
class LoginViewModel @Inject constructor(private val sessions: SessionRepository) : ViewModel() {
    private val state = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = state.asStateFlow()

    fun onUsernameChange(username: String) = edit { it.copy(username = username) }

    fun onPasswordChange(password: String) = edit { it.copy(password = password) }

    /** The form stays as sent until the answer: a password manager saves what it shows then. */
    private fun edit(change: (LoginUiState) -> LoginUiState) = state.update { if (it.submitting) it else change(it) }

    fun onSubmit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(submitting = true, error = null) }
        viewModelScope.launch {
            val result = sessions.signIn(current.username, current.password)
            state.update {
                // The password does not stay in memory once it served.
                val password = if (result == SignInResult.SignedIn) "" else it.password
                it.copy(password = password, submitting = false, error = result.toError())
            }
        }
    }
}

private fun SignInResult.toError(): LoginError? = when (this) {
    SignInResult.SignedIn -> null
    SignInResult.WrongCredentials -> LoginError.WrongCredentials
    is SignInResult.Locked -> LoginError.Locked(retryAfter?.roundedUpToMinutes())
    SignInResult.NoConnection -> LoginError.NoConnection
    SignInResult.Failed -> LoginError.Failed
}
