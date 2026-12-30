package app.beverageinventory.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.RecordedCount
import app.beverageinventory.data.sync.RecordedEdit
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.ui.format.dayAndTime
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The current units of one product in a count. [id] is of the product. */
data class CountedProduct(
    val id: UUID,
    /** Null when this phone does not know the product. */
    val name: String?,
    val units: Int,
    val note: String?,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountedProduct(id=$id)"
}

/** An edit of the report; [time] is when it was made, on this phone's clock. */
data class ReportEdit(
    val id: UUID,
    /** Null when this phone does not know the product. */
    val product: String?,
    /** Null when this phone does not know the author. */
    val author: String?,
    val time: String,
    /** Null for a product that the report did not have. */
    val oldUnits: Int?,
    val newUnits: Int,
    val status: SendStatus,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "ReportEdit(id=$id, status=$status)"
}

/** One report. The times are on this phone's clock (see [Period]). */
data class CountDetail(
    /** Null when this phone does not know the author. */
    val author: String?,
    /** When it ended. */
    val time: String,
    val status: SendStatus,
    val products: List<CountedProduct>,
    /** Null for a count from before the reports, which has only its end. */
    val start: String? = null,
    /** Newest first. Empty also for who may not see them. */
    val edits: List<ReportEdit> = emptyList(),
    val canEdit: Boolean = false,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountDetail(status=$status, products=${products.size})"
}

/** [count] is null while the count is being read. A count is never deleted, so it is always found. */
data class CountDetailUiState(val count: CountDetail? = null)

/** One report of the history, with its edits for who may make one (#66, #135). */
@HiltViewModel(assistedFactory = CountDetailViewModel.Factory::class)
class CountDetailViewModel @AssistedInject constructor(
    @Assisted countId: UUID,
    history: CountHistoryRepository,
    clock: Clock,
) : ViewModel() {
    private val time = dayAndTime(clock)
    private val period = PeriodFormat(clock)

    val uiState: StateFlow<CountDetailUiState> = history.observeCount(countId)
        .map { CountDetailUiState(it?.toDetail()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), CountDetailUiState())

    private fun RecordedCount.toDetail(): CountDetail {
        val (start, end) = period.of(summary.startedAt, summary.countedAt)
        return CountDetail(
            author = summary.authorName,
            time = end,
            status = status,
            products = lines.map { CountedProduct(it.productId, it.product?.name, it.quantity, it.note) },
            start = start,
            // The pull brings the edits to every phone, and the screen decides who sees them (#133).
            edits = if (isTheirs) edits.map { it.toEdit() } else emptyList(),
            canEdit = canBeEdited,
        )
    }

    private fun RecordedEdit.toEdit() = ReportEdit(
        id = summary.id,
        product = summary.productName,
        author = summary.authorName,
        time = time.format(summary.editedAt),
        oldUnits = summary.oldQuantity,
        newUnits = summary.newQuantity,
        status = status,
    )

    @AssistedFactory
    interface Factory {
        fun create(countId: UUID): CountDetailViewModel
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
