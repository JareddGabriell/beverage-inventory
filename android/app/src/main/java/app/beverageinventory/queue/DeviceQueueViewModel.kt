package app.beverageinventory.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.sync.DeviceQueueRepository
import app.beverageinventory.data.sync.QueuedChange
import app.beverageinventory.ui.format.dayAndTime
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What a queued change is. */
enum class QueueItemKind { Count, CountEdit, Order, Settings, Supplier, SupplierDeletion, Product, ProductDeletion }

/** A change of the queue as the screen shows it; [time] is when it was made, on this phone's clock. */
data class QueueItem(
    val id: Long,
    val kind: QueueItemKind,
    val name: String?,
    val author: String?,
    val time: String,
    val rejectionReason: String? = null,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "QueueItem(id=$id, kind=$kind)"
}

/**
 * [pending] is null while the queue is being read. [notReceivingSince] is
 * when the pull got stuck, or null while the changes of the server arrive.
 */
data class DeviceQueueUiState(
    val pending: List<QueueItem>? = null,
    val rejected: List<QueueItem> = emptyList(),
    val notReceivingSince: String? = null,
)

/** The queue of this device, read-only (#62). */
@HiltViewModel
class DeviceQueueViewModel @Inject constructor(queue: DeviceQueueRepository, clock: Clock) : ViewModel() {
    private val time = dayAndTime(clock)

    val uiState: StateFlow<DeviceQueueUiState> = queue.queue
        .map { queued ->
            DeviceQueueUiState(
                pending = queued.pending.map { it.toItem() },
                rejected = queued.rejected.map { it.toItem() },
                notReceivingSince = queued.pullStuckSince?.let(time::format),
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), DeviceQueueUiState())

    private fun QueuedChange.toItem() = QueueItem(
        id = id,
        kind = when (type) {
            OutboxEntityType.COUNT -> QueueItemKind.Count
            OutboxEntityType.COUNT_EDIT -> QueueItemKind.CountEdit
            OutboxEntityType.ORDER -> QueueItemKind.Order
            OutboxEntityType.SETTINGS -> QueueItemKind.Settings
            OutboxEntityType.SUPPLIER -> if (deletion) QueueItemKind.SupplierDeletion else QueueItemKind.Supplier
            OutboxEntityType.PRODUCT -> if (deletion) QueueItemKind.ProductDeletion else QueueItemKind.Product
        },
        name = name,
        author = authorName,
        time = time.format(createdAt),
        rejectionReason = rejectionReason,
    )

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
