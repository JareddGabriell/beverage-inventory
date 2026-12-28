package app.beverageinventory.order

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.domain.OrderItem
import app.beverageinventory.domain.OrderMessage
import app.beverageinventory.domain.SupplierOrder
import app.beverageinventory.domain.SupplierRules
import app.beverageinventory.domain.WhatsAppLink
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A product of the order. [packages] is the suggestion, or what the manager made of it. */
data class OrderLine(
    val productId: UUID,
    val name: String,
    val countedUnits: Int,
    val target: Int,
    val unitsPerPackage: Int,
    val packages: Int,
) {
    val units: Long get() = packages.toLong() * unitsPerPackage

    /** Leaves the name out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "OrderLine(productId=$productId, packages=$packages)"
}

data class SupplierOrderUiState(
    /** Null while the order is being read. */
    val supplierName: String? = null,
    /** The number as people write it, or null when the supplier has none. */
    val whatsapp: String? = null,
    val lines: List<OrderLine> = emptyList(),
    /** The text to send: the approved template, or what the manager typed over it. */
    val message: String = "",
    /** The message was edited by hand, and the quantities changed after that. */
    val outdated: Boolean = false,
    /** There is nothing to order from this supplier any more. */
    val gone: Boolean = false,
    /** The last attempt to open WhatsApp found no app for the link. */
    val cannotOpen: Boolean = false,
) {
    val canSend: Boolean get() = message.isNotBlank() && lines.any { it.packages > 0 }

    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String =
        "SupplierOrderUiState(lines=${lines.size}, outdated=$outdated, gone=$gone, cannotOpen=$cannotOpen)"
}

/** What the screen does once, outside the composition. */
sealed interface OrderEffect {
    /** Opens the `wa.me` [link], which carries the number and the text. */
    data class OpenWhatsApp(val link: String) : OrderEffect {
        /** Leaves the link out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "OpenWhatsApp"
    }

    /** Puts the message on the clipboard. */
    data class Copy(val text: String) : OrderEffect {
        /** Leaves the text out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "Copy"
    }
}

/** The review of the suggested order of one supplier (#67). Nothing of it is stored in the database. */
@HiltViewModel(assistedFactory = SupplierOrderViewModel.Factory::class)
class SupplierOrderViewModel @AssistedInject constructor(
    @Assisted private val supplierId: UUID,
    orders: OrderRepository,
    private val message: OrderMessage,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val state = MutableStateFlow(SupplierOrderUiState())
    val uiState: StateFlow<SupplierOrderUiState> = state.asStateFlow()

    private val effectChannel = Channel<OrderEffect>(Channel.BUFFERED)
    val effects: Flow<OrderEffect> = effectChannel.receiveAsFlow()

    /** The order as suggested now; null while it is being read, and once there is nothing to order. */
    private var order: SupplierOrder? = null

    init {
        viewModelScope.launch {
            orders.observeOrder(supplierId).collect {
                order = it
                show()
            }
        }
    }

    /** The packages the manager chose, by product id. Kept for the end of the process, and gone with the screen. */
    private var adjusted: Map<UUID, Int>
        get() = saved.get<HashMap<String, Int>>(ADJUSTED).orEmpty().mapKeys { UUID.fromString(it.key) }
        set(value) {
            saved[ADJUSTED] = value.mapKeysTo(HashMap()) { "${it.key}" }
        }

    /** What the manager typed over the message, or null while the message follows the quantities. */
    private var typed: String?
        get() = saved[TYPED]
        set(value) {
            saved[TYPED] = value
        }

    /** The units ordered when the manager started to type. Not the text: its date changes with the day. */
    private var typedOver: HashMap<String, Long>?
        get() = saved[TYPED_OVER]
        set(value) {
            saved[TYPED_OVER] = value
        }

    /** Shows the order with what the manager changed in it. */
    private fun show() {
        val order = order
        if (order == null) {
            state.value = SupplierOrderUiState(gone = true)
            return
        }
        val adjusted = adjusted
        val lines = order.items.mapNotNull { item -> item.toLine(adjusted[item.product.id]) }
        state.update {
            SupplierOrderUiState(
                supplierName = order.supplier.name,
                whatsapp = order.supplier.whatsapp?.let(SupplierRules::formattedWhatsapp),
                lines = lines,
                message = typed ?: message.textOf(order, adjusted),
                outdated = typed != null && typedOver != lines.orderedUnits(),
                cannotOpen = it.cannotOpen,
            )
        }
    }

    /** Only a product with stock levels is suggested, so there is always a line. */
    private fun OrderItem.toLine(adjusted: Int?): OrderLine? = product.stockLevels?.let { levels ->
        OrderLine(product.id, product.name, countedUnits, levels.target, product.unitsPerPackage, adjusted ?: packages)
    }

    /** The units of each product in the message, by product id. */
    private fun List<OrderLine>.orderedUnits(): HashMap<String, Long> =
        filter { it.packages > 0 }.associateTo(HashMap()) { "${it.productId}" to it.units }

    /** Dates the message again: the screen can stay open past midnight. */
    fun onResume() {
        if (order != null) show()
    }

    fun onAddPackage(productId: UUID) = adjust(productId, by = 1)

    fun onRemovePackage(productId: UUID) = adjust(productId, by = -1)

    private fun adjust(productId: UUID, by: Int) {
        val line = state.value.lines.find { it.productId == productId } ?: return
        adjusted += productId to (line.packages + by).coerceAtLeast(0)
        show()
    }

    fun onMessageChange(text: String) {
        val order = order ?: return
        if (text == message.textOf(order, adjusted)) return onRebuildMessage()
        if (typed == null) typedOver = state.value.lines.orderedUnits()
        typed = text
        show()
    }

    /** Drops what was typed: the message follows the quantities again. */
    fun onRebuildMessage() {
        if (order == null) return
        typed = null
        typedOver = null
        show()
    }

    fun onSend() {
        val order = order ?: return
        show()
        if (!state.value.canSend) return
        state.update { it.copy(cannotOpen = false) }
        effectChannel.trySend(OrderEffect.OpenWhatsApp(WhatsAppLink.of(order.supplier.whatsapp, state.value.message)))
    }

    fun onCopy() {
        if (order == null) return
        show()
        if (state.value.canSend) effectChannel.trySend(OrderEffect.Copy(state.value.message))
    }

    fun onCannotOpen() = state.update { it.copy(cannotOpen = true) }

    @AssistedFactory
    interface Factory {
        fun create(supplierId: UUID): SupplierOrderViewModel
    }

    private companion object {
        /** The keys of the review in the saved state. */
        const val ADJUSTED = "adjusted"
        const val TYPED = "typed"
        const val TYPED_OVER = "typedOver"
    }
}
