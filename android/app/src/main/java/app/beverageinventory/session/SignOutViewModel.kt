package app.beverageinventory.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.OutboxRepository
import app.beverageinventory.data.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** [pendingToConfirm] is how many items the warning tells about; null while it does not show. */
data class SignOutUiState(val pendingToConfirm: Int? = null)

/**
 * Signing out, with a warning first when this device still has items to send
 * (#56). The app root shows the login once the session is gone.
 */
@HiltViewModel
class SignOutViewModel @Inject constructor(
    private val outbox: OutboxRepository,
    private val sessions: SessionRepository,
) : ViewModel() {
    private val state = MutableStateFlow(SignOutUiState())
    val uiState: StateFlow<SignOutUiState> = state.asStateFlow()

    fun onSignOut() {
        viewModelScope.launch {
            val pending = outbox.pendingCount()
            if (pending == 0) sessions.signOut() else state.value = SignOutUiState(pendingToConfirm = pending)
        }
    }

    fun onConfirm() {
        state.value = SignOutUiState()
        viewModelScope.launch { sessions.signOut() }
    }

    fun onDismiss() {
        state.value = SignOutUiState()
    }
}
