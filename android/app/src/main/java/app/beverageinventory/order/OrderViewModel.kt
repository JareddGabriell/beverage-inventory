package app.beverageinventory.order

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CountedLine
import app.beverageinventory.data.local.CountedStock
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.domain.CountOrder
import app.beverageinventory.domain.OrderMessage
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.Supplier
import app.beverageinventory.domain.SupplierOrder
import app.beverageinventory.domain.SupplierRules
import app.beverageinventory.domain.WhatsAppLink
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Why a product of the count cannot be ordered. */
enum class OrderObstacle { ProductDeleted, SupplierDeleted, ProductUnknown, SupplierUnknown }

/** How a product is sold: its type and the units it holds. */
data class SoldAs(val type: PackageType, val units: Int)

/** A product of the count, and the packages typed for it. */
data class OrderLine(
    val productId: UUID,
    /** Null when this phone does not have the product. */
    val name: String?,
    /** The name of its supplier, which tells products of the same name apart. Null for one that is deleted or not on this phone. */
    val supplier: String?,
    /** Null when this phone does not have the product. */
    val soldAs: SoldAs?,
    val countedUnits: Int,
    val packages: String = "",
    /** The packages could not be read, until the field changes. */
    val refused: Boolean = false,
    /** Null for a product that can be ordered. */
    val obstacle: OrderObstacle? = null,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "OrderLine(productId=$productId, refused=$refused, obstacle=$obstacle)"
}

/** The message to one supplier. */
data class SupplierMessage(
    val supplierId: UUID,
    val supplier: String,
    /** The number as people write it, or null when the supplier has none. */
    val whatsapp: String?,
    /** The text to send: the approved template, or what the manager typed over it. */
    val text: String,
    /** The text was edited by hand, and the order changed after that. */
    val outdated: Boolean = false,
    /** WhatsApp was already opened with a message to this supplier. */
    val opened: Boolean = false,
    /** What was opened in WhatsApp is not what the order or the message says now. */
    val changed: Boolean = false,
    /** The last attempt to open WhatsApp found no app for the link. */
    val cannotOpen: Boolean = false,
) {
    val canSend: Boolean get() = text.isNotBlank()

    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String =
        "SupplierMessage(supplierId=$supplierId, outdated=$outdated, opened=$opened, changed=$changed, cannotOpen=$cannotOpen)"
}

data class OrderUiState(
    /** False while the count is being read. */
    val loaded: Boolean = false,
    /** Every product of the count, by name. */
    val lines: List<OrderLine> = emptyList(),
    /** A product to bring into view: the first one whose packages were refused. */
    val reveal: UUID? = null,
    /** The manager typed the packages and now reads the messages. */
    val reviewing: Boolean = false,
    /** One message for each supplier with something to order, by name. Empty until the review. */
    val messages: List<SupplierMessage> = emptyList(),
    /** The names of the suppliers already opened in WhatsApp that have nothing left in the order. */
    val withdrawn: List<String> = emptyList(),
    /** The confirmation of leaving an order with packages typed is open. */
    val leaving: Boolean = false,
) {
    /** A number that cannot be read counts too: the review then refuses it, and says so. */
    val canReview: Boolean get() = lines.any { it.obstacle == null && CountOrder.packagesOf(it.packages) != 0 }

    /** The parts leave the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "OrderUiState(loaded=$loaded, lines=$lines, reviewing=$reviewing, messages=$messages)"
}

/** What the screen does once, outside the composition. */
sealed interface OrderEffect {
    /** Opens the `wa.me` [link], which carries the number and the text, for the supplier [supplierId]. */
    data class OpenWhatsApp(val supplierId: UUID, val link: String) : OrderEffect {
        /** Leaves the link out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "OpenWhatsApp(supplierId=$supplierId)"
    }

    /** Puts the message on the clipboard. */
    data class Copy(val text: String) : OrderEffect {
        /** Leaves the text out, so a log line cannot carry it (security.md). */
        override fun toString(): String = "Copy"
    }
}

/**
 * The order the manager builds from one count (#121): first the packages of
 * each product, then one message for each supplier. Both steps share this
 * ViewModel, so the order lasts until the last supplier. Nothing of it is
 * stored in the database.
 */
@HiltViewModel(assistedFactory = OrderViewModel.Factory::class)
class OrderViewModel @AssistedInject constructor(
    @Assisted countId: UUID,
    orders: OrderRepository,
    private val message: OrderMessage,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val state = MutableStateFlow(OrderUiState())
    val uiState: StateFlow<OrderUiState> = state.asStateFlow()

    private val effectChannel = Channel<OrderEffect>(Channel.BUFFERED)
    val effects: Flow<OrderEffect> = effectChannel.receiveAsFlow()

    /** The count and the catalog as they are now, or null while they are being read. */
    private var stock: CountedStock? = null

    // What the manager did is kept for the end of the process, by product or
    // supplier id, and is gone with the screen.

    /** The packages as typed. */
    private var packages: Map<String, String> by SavedMap(PACKAGES)

    /** The messages typed over the built ones. */
    private var edited: Map<String, String> by SavedMap(EDITED)

    /** The lines of the built message when the manager started to type over it. Not its text: the date changes with the day. */
    private var editedOver: Map<String, ArrayList<String>> by SavedMap(EDITED_OVER)

    /** The suppliers whose message was opened in WhatsApp, with what it said then ([content]). */
    private var opened: Map<String, ArrayList<String>> by SavedMap(OPENED)

    private var reviewing: Boolean
        get() = saved[REVIEWING] ?: false
        set(value) {
            saved[REVIEWING] = value
        }

    private var refused: Set<UUID> = emptySet()
    private var reveal: UUID? = null
    private var cannotOpen: Set<UUID> = emptySet()
    private var leaving = false

    init {
        viewModelScope.launch {
            orders.observeCount(countId).collect {
                stock = it
                show()
            }
        }
    }

    /** Shows the count with what the manager did over it. */
    private fun show() {
        val stock = stock ?: return
        val orders = ordersOf(stock)
        val now = OrderUiState(
            loaded = true,
            lines = stock.lines.map { it.toOrderLine(stock.suppliers) },
            reveal = reveal,
            reviewing = reviewing,
            messages = if (reviewing) orders.map { it.toMessage() } else emptyList(),
            withdrawn = stock.suppliers
                .filter { supplier -> "${supplier.id}" in opened && orders.none { it.supplier.id == supplier.id } }
                .map { it.name },
        )
        // A pull can delete the last product with packages while the question is open.
        leaving = leaving && now.canReview
        state.value = now.copy(leaving = leaving)
    }

    private fun CountedLine.toOrderLine(suppliers: List<Supplier>): OrderLine {
        val supplier = suppliers.find { it.id == product?.supplierId }
        val obstacle = when {
            product == null -> OrderObstacle.ProductUnknown
            supplier == null -> OrderObstacle.SupplierUnknown
            // Deleting a supplier deletes its products too: it tells more than they do.
            supplier.isDeleted -> OrderObstacle.SupplierDeleted
            product.isDeleted -> OrderObstacle.ProductDeleted
            else -> null
        }
        return OrderLine(
            productId = productId,
            name = product?.name,
            supplier = supplier?.takeUnless { it.isDeleted }?.name,
            soldAs = product?.let { SoldAs(it.packageType, it.unitsPerPackage) },
            countedUnits = units,
            packages = packages["$productId"].orEmpty(),
            // Without its field, the number could not be corrected.
            refused = obstacle == null && productId in refused,
            obstacle = obstacle,
        )
    }

    private fun ordersOf(stock: CountedStock): List<SupplierOrder> = CountOrder.of(
        suppliers = stock.suppliers,
        products = stock.lines.mapNotNull { it.product },
        countedUnits = stock.lines.associate { it.productId to it.units },
        packages = stock.lines.associate { it.productId to (CountOrder.packagesOf(packages["${it.productId}"].orEmpty()) ?: 0) },
    )

    private fun SupplierOrder.toMessage(): SupplierMessage {
        val id = "${supplier.id}"
        return SupplierMessage(
            supplierId = supplier.id,
            supplier = supplier.name,
            whatsapp = supplier.whatsapp?.let(SupplierRules::formattedWhatsapp),
            text = edited[id] ?: message.textOf(this),
            outdated = id in edited && editedOver[id] != message.linesOf(this),
            opened = id in opened,
            changed = id in opened && opened[id] != content(this),
            cannotOpen = supplier.id in cannotOpen,
        )
    }

    /** What a message says, without its date: a new day is not a change of the order. */
    private fun content(order: SupplierOrder): ArrayList<String> =
        ArrayList(message.linesOf(order) + listOfNotNull(edited["${order.supplier.id}"]))

    private fun orderOf(supplierId: UUID): SupplierOrder? = stock?.let(::ordersOf)?.find { it.supplier.id == supplierId }

    /** Back in the products: asks first when it would lose what was typed. */
    fun onLeave() {
        leaving = true
        show()
    }

    fun onStay() {
        leaving = false
        show()
    }

    /** Dates the messages again: the screen can stay open past midnight. */
    fun onResume() = show()

    fun onPackagesChange(productId: UUID, packages: String) {
        this.packages += "$productId" to packages
        refused -= productId
        show()
    }

    /** Builds the messages, or refuses the numbers that cannot be read and brings the first one into view. */
    fun onReview() {
        if (!state.value.canReview) return
        val unread = state.value.lines.filter { it.obstacle == null && CountOrder.packagesOf(it.packages) == null }
        refused = unread.map { it.productId }.toSet()
        reveal = unread.firstOrNull()?.productId
        reviewing = unread.isEmpty()
        show()
    }

    /** The list went to where the state asked. */
    fun onScrolled() {
        reveal = null
        show()
    }

    fun onBackToPackages() {
        reviewing = false
        show()
    }

    fun onMessageChange(supplierId: UUID, text: String) {
        val order = orderOf(supplierId) ?: return
        if (text == message.textOf(order)) return onRebuildMessage(supplierId)
        val id = "$supplierId"
        if (id !in edited) editedOver += id to ArrayList(message.linesOf(order))
        edited += id to text
        show()
    }

    /** Drops what was typed: the message follows the order again. */
    fun onRebuildMessage(supplierId: UUID) {
        edited -= "$supplierId"
        editedOver -= "$supplierId"
        show()
    }

    fun onSend(supplierId: UUID) {
        cannotOpen -= supplierId
        val text = textToSend(supplierId) ?: return
        val number = orderOf(supplierId)?.supplier?.whatsapp
        effectChannel.trySend(OrderEffect.OpenWhatsApp(supplierId, WhatsAppLink.of(number, text)))
    }

    /** The phone opened the link. What the manager then did in WhatsApp, the app cannot know. */
    fun onOpened(supplierId: UUID) {
        val order = orderOf(supplierId) ?: return
        opened += "$supplierId" to content(order)
        show()
    }

    fun onCannotOpen(supplierId: UUID) {
        cannotOpen += supplierId
        show()
    }

    fun onCopy(supplierId: UUID) {
        textToSend(supplierId)?.let { effectChannel.trySend(OrderEffect.Copy(it)) }
    }

    /** The message with the date of now, which the screen shows too, or null when there is nothing to send. */
    private fun textToSend(supplierId: UUID): String? {
        show()
        return state.value.messages.find { it.supplierId == supplierId && it.canSend }?.text
    }

    /** A map in the saved state, which takes a HashMap and not every Map. */
    private inner class SavedMap<V>(private val key: String) : ReadWriteProperty<Any?, Map<String, V>> {
        override fun getValue(thisRef: Any?, property: KProperty<*>): Map<String, V> =
            saved.get<HashMap<String, V>>(key).orEmpty()

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: Map<String, V>) {
            saved[key] = HashMap(value)
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(countId: UUID): OrderViewModel
    }

    private companion object {
        /** The keys of the order in the saved state. */
        const val PACKAGES = "packages"
        const val REVIEWING = "reviewing"
        const val EDITED = "edited"
        const val EDITED_OVER = "editedOver"
        const val OPENED = "opened"
    }
}
