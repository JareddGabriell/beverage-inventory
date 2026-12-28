package app.beverageinventory.order

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.OrderRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** The suggested order of one supplier, as the list shows it. */
data class OrderSummary(val supplierId: UUID, val supplier: String, val products: Int) {
    /** Leaves the name out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "OrderSummary(supplierId=$supplierId, products=$products)"
}

/** [orders] is null while they are being read. */
data class OrdersUiState(val orders: List<OrderSummary>? = null)

/** The suppliers with something to order, from the latest counts on this device (#67). */
@HiltViewModel
class OrdersViewModel @Inject constructor(orders: OrderRepository) : ViewModel() {
    val uiState: StateFlow<OrdersUiState> = orders.observeOrders()
        .map { found -> OrdersUiState(found.map { OrderSummary(it.supplier.id, it.supplier.name, it.items.size) }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), OrdersUiState())

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
