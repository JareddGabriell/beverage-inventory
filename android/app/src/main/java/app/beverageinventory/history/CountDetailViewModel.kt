package app.beverageinventory.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.RecordedCount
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

/** The units of one product in a count. */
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

/** One count; [time] is when it was made, on this phone's clock. */
data class CountDetail(
    /** Null when this phone does not know the supplier. */
    val supplier: String?,
    /** Null when this phone does not know the author. */
    val author: String?,
    val time: String,
    val status: SendStatus,
    val products: List<CountedProduct>,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountDetail(status=$status, products=${products.size})"
}

/** [count] is null while the count is being read. A count is never deleted, so it is always found. */
data class CountDetailUiState(val count: CountDetail? = null)

/** One count of the history, read-only (#66). */
@HiltViewModel(assistedFactory = CountDetailViewModel.Factory::class)
class CountDetailViewModel @AssistedInject constructor(
    @Assisted countId: UUID,
    history: CountHistoryRepository,
    clock: Clock,
) : ViewModel() {
    private val time = dayAndTime(clock)

    val uiState: StateFlow<CountDetailUiState> = history.observeCount(countId)
        .map { CountDetailUiState(it?.toDetail()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), CountDetailUiState())

    private fun RecordedCount.toDetail() = CountDetail(
        supplier = summary.supplierName,
        author = summary.authorName,
        time = time.format(summary.countedAt),
        status = status,
        products = lines.map { CountedProduct(it.id, it.productName, it.quantity, it.note) },
    )

    @AssistedFactory
    interface Factory {
        fun create(countId: UUID): CountDetailViewModel
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
