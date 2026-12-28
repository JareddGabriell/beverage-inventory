package app.beverageinventory.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CountSummary
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.ui.format.dayAndTime
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** A count of the list; [time] is when it was made, on this phone's clock. */
data class HistoryItem(
    val id: UUID,
    /** Null when this phone does not know the supplier. */
    val supplier: String?,
    /** Null when this phone does not know the author. */
    val author: String?,
    val time: String,
    val itemCount: Int,
    val hasNotes: Boolean,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "HistoryItem(id=$id)"
}

/** [counts] is null while the history is being read. */
data class CountHistoryUiState(val counts: List<HistoryItem>? = null)

/** Every count of every phone, newest first and read-only (#66). */
@HiltViewModel
class CountHistoryViewModel @Inject constructor(history: CountHistoryRepository, clock: Clock) : ViewModel() {
    private val time = dayAndTime(clock)

    val uiState: StateFlow<CountHistoryUiState> = history.counts
        .map { counts -> CountHistoryUiState(counts.map { it.toItem() }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), CountHistoryUiState())

    private fun CountSummary.toItem() =
        HistoryItem(id, supplierName, authorName, time.format(countedAt), itemCount, hasNotes)

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
