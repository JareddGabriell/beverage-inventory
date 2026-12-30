package app.beverageinventory.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CountSummary
import app.beverageinventory.data.sync.CountHistoryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** A report of the list. The times are on this phone's clock (see [Period]). */
data class HistoryItem(
    val id: UUID,
    /** Null when this phone does not know the author. */
    val author: String?,
    /** When it ended. */
    val time: String,
    val itemCount: Int,
    val hasNotes: Boolean,
    /** Null for a count from before the reports, which has only its end. */
    val start: String? = null,
    val edited: Boolean = false,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "HistoryItem(id=$id)"
}

/** [counts] is null while the history is being read. */
data class CountHistoryUiState(val counts: List<HistoryItem>? = null)

/** The reports of every phone, newest first (#66, #135). */
@HiltViewModel
class CountHistoryViewModel @Inject constructor(history: CountHistoryRepository, clock: Clock) : ViewModel() {
    private val period = PeriodFormat(clock)

    val uiState: StateFlow<CountHistoryUiState> = history.counts
        .map { counts -> CountHistoryUiState(counts.map { it.toItem() }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), CountHistoryUiState())

    private fun CountSummary.toItem(): HistoryItem {
        val (start, end) = period.of(startedAt, countedAt)
        return HistoryItem(id, authorName, time = end, itemCount, hasNotes, start, edited)
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
