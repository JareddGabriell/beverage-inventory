package app.beverageinventory.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.sync.SyncState
import app.beverageinventory.data.sync.SyncStateRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the sync indicator says. */
sealed interface SyncIndicatorUiState {
    /** The queue is being read; the indicator does not show yet. */
    data object Loading : SyncIndicatorUiState

    data object Synced : SyncIndicatorUiState

    data class Sending(val items: Int) : SyncIndicatorUiState

    data class Offline(val queued: Int) : SyncIndicatorUiState
}

/** The state of the sync for the indicator at the top of the tabs. */
@HiltViewModel
class SyncIndicatorViewModel @Inject constructor(sync: SyncStateRepository) : ViewModel() {
    val uiState: StateFlow<SyncIndicatorUiState> = sync.state
        .map { it.toUiState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SyncIndicatorUiState.Loading)

    /** What waits for the manager reads as synced: the queue screen is where it shows (#62). */
    private fun SyncState.toUiState(): SyncIndicatorUiState = when (this) {
        is SyncState.Synced -> SyncIndicatorUiState.Synced
        is SyncState.Sending -> SyncIndicatorUiState.Sending(items)
        is SyncState.Offline -> SyncIndicatorUiState.Offline(queued)
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
