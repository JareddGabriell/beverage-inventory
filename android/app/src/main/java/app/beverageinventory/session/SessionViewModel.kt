package app.beverageinventory.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** Whether someone is signed in, which decides what the app shows. */
sealed interface AppUiState {
    /** The stored session is being read. */
    data object Loading : AppUiState

    data object SignedOut : AppUiState

    data class SignedIn(val userId: String, val username: String, val isManager: Boolean) : AppUiState {
        /** Leaves the username out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "SignedIn"
    }
}

/** The app root: the login while signed out, the app once a session is stored. */
@HiltViewModel
class SessionViewModel @Inject constructor(sessions: SessionRepository) : ViewModel() {
    val uiState: StateFlow<AppUiState> = sessions.session
        .map { session -> session?.let { AppUiState.SignedIn(it.userId, it.username, it.isManager) } ?: AppUiState.SignedOut }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), AppUiState.Loading)

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
