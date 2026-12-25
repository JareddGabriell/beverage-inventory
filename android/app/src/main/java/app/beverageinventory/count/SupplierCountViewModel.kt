package app.beverageinventory.count

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.LastCount
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.StockCountEntity
import app.beverageinventory.data.local.StockCountItemEntity
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.local.stockLevels
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.domain.CountRules
import app.beverageinventory.domain.TypedUnits
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The units of a product in its last count; [time] is when it was made, on this phone's clock. */
data class PreviousCount(val units: Int, val time: String)

/** A product of the count: what is known about it, and what was typed. */
data class CountItem(
    val productId: UUID,
    val name: String,
    val description: String?,
    val unitsPerPackage: Int,
    /** Null for a product never counted. */
    val lastCount: PreviousCount? = null,
    /** The minimum stock, when the last count is at or below it: the product is low. */
    val reachedMinimum: Int? = null,
    val units: String = "",
    /** Null until the user adds one. */
    val note: String? = null,
    /** The units could not be read, until the field changes. */
    val refused: Boolean = false,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountItem(productId=$productId, refused=$refused)"
}

data class SupplierCountUiState(
    /** Null while the supplier is being read. */
    val supplierName: String? = null,
    val items: List<CountItem> = emptyList(),
    /** The supplier was deleted on another phone: there is nothing to count. */
    val gone: Boolean = false,
    /** How many products have no units, while the confirmation of an incomplete count is open. */
    val leftOut: Int? = null,
    /** The confirmation of leaving with a count that is not saved is open. */
    val leaving: Boolean = false,
    val saving: Boolean = false,
    /** The count is saved or discarded: the screen closes. */
    val finished: Boolean = false,
) {
    /** Something was typed that leaving would lose. */
    val unsaved: Boolean
        get() = !gone && !saving && !finished && items.any { it.units.isNotBlank() || !it.note.isNullOrBlank() }

    /** A count needs at least one product with something typed: the server refuses an empty one. */
    val canSave: Boolean get() = items.any { it.units.isNotBlank() } && !gone && !saving && !finished

    /** Leaves the typed values out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "SupplierCountUiState(items=${items.size}, gone=$gone, leftOut=$leftOut, " +
        "leaving=$leaving, saving=$saving, finished=$finished)"
}

/** A new count of one supplier's products (#65). It is saved once and never edited. */
@HiltViewModel(assistedFactory = SupplierCountViewModel.Factory::class)
class SupplierCountViewModel @AssistedInject constructor(
    @Assisted private val supplierId: UUID,
    catalog: CatalogRepository,
    private val counts: CountRepository,
    private val sessions: SessionRepository,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    // LANDMINE: one state for the typed text and for what Room says, updated in
    // place. With a combine() of the two, a typed character would come back to
    // its field a moment later, and fast typing would lose some.
    private val state = MutableStateFlow(SupplierCountUiState())
    val uiState: StateFlow<SupplierCountUiState> = state.asStateFlow()

    /** Day and time on the phone's clock. A pattern of numbers only: the words stay in strings.xml. */
    private val time = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(clock.zone)

    init {
        viewModelScope.launch {
            combine(
                catalog.observeSupplier(supplierId),
                catalog.observeProducts(supplierId),
                counts.observeLastCounts(supplierId),
                ::Triple,
            ).collect { (supplier, products, lastCounts) -> show(supplier, products, lastCounts) }
        }
    }

    /** Shows the catalog as it is now, and keeps what was typed for the products that are still there. */
    private fun show(supplier: SupplierEntity?, products: List<ProductEntity>, lastCounts: List<LastCount>) = state.update {
        if (supplier == null) {
            // A count being saved goes on: the server takes it, as history.
            return@update if (it.saving || it.finished) it else it.copy(items = emptyList(), gone = true, leftOut = null, leaving = false)
        }
        val shown = it.items.associateBy(CountItem::productId)
        val last = lastCounts.associateBy(LastCount::productId)
        val items = products.map { product ->
            val item = product.toItem(last[product.id])
            shown[product.id]?.let { old -> item.copy(units = old.units, note = old.note, refused = old.refused) }
                ?: item.copy(units = savedTexts(UNITS)["${product.id}"].orEmpty(), note = savedTexts(NOTES)["${product.id}"])
        }
        it.copy(
            supplierName = supplier.name,
            gone = false,
            items = items,
            // An open confirmation is about the products of now, and closes when there is nothing left to confirm.
            leftOut = it.leftOut?.let { items.leftOut() }?.takeIf { left -> left in 1..<items.size },
        ).let { now -> now.copy(leaving = now.leaving && now.unsaved) }
    }

    private fun List<CountItem>.leftOut(): Int = count { CountRules.unitsOf(it.units) == TypedUnits.Empty }

    /** What was typed before Android ended the process, by product id. */
    private fun savedTexts(key: String): Map<String, String> = saved.get<HashMap<String, String>>(key).orEmpty()

    private fun ProductEntity.toItem(last: LastCount?) = CountItem(
        productId = id,
        name = name,
        description = description,
        unitsPerPackage = unitsPerPackage,
        lastCount = last?.let { PreviousCount(it.quantity, time.format(it.countedAt)) },
        reachedMinimum = last?.let { stockLevels()?.takeIf { levels -> levels.isLow(it.quantity) } }?.minimum,
    )

    fun onUnitsChange(productId: UUID, units: String) = edit(productId) { it.copy(units = units, refused = false) }

    /** Adds the units of one package. What cannot be read stays as typed, and its field says so. */
    fun onAddPackage(productId: UUID) = edit(productId) {
        val units = CountRules.plusPackage(it.units, it.unitsPerPackage)
        if (units == null) it.copy(refused = true) else it.copy(units = units.toString(), refused = false)
    }

    fun onAddNote(productId: UUID) = edit(productId) { it.copy(note = it.note.orEmpty()) }

    fun onNoteChange(productId: UUID, note: String) = edit(productId) { it.copy(note = note.take(MAX_NOTE_LENGTH)) }

    private fun edit(productId: UUID, change: (CountItem) -> CountItem) {
        state.update {
            it.copy(items = it.items.map { item -> if (item.productId == productId) change(item) else item })
        }
        val items = state.value.items
        saved[UNITS] = items.filter { it.units.isNotEmpty() }.associateTo(HashMap()) { "${it.productId}" to it.units }
        saved[NOTES] = items.filter { it.note != null }.associateTo(HashMap()) { "${it.productId}" to it.note.orEmpty() }
    }

    /** Saves the count, or first asks about the products without units. */
    fun onSave() {
        val current = state.value
        if (!current.canSave) return
        val leftOut = current.items.leftOut()
        when {
            current.items.any { CountRules.unitsOf(it.units) == TypedUnits.Refused } -> state.update {
                it.copy(items = it.items.map { item -> item.copy(refused = CountRules.unitsOf(item.units) == TypedUnits.Refused) })
            }
            leftOut > 0 -> state.update { it.copy(leftOut = leftOut) }
            else -> save(current.items)
        }
    }

    /** The user goes back: asks first when that would lose something typed. */
    fun onLeave() = state.update { it.copy(leaving = it.unsaved) }

    fun onStay() = state.update { it.copy(leaving = false) }

    fun onDiscard() = state.update { if (it.leaving) it.copy(leaving = false, finished = true) else it }

    fun onDismissIncomplete() = state.update { it.copy(leftOut = null) }

    fun onConfirmIncomplete() {
        val current = state.value
        if (current.leftOut != null && current.canSave) save(current.items)
    }

    /** Without a signed-in user nothing is saved, and the app root leaves this screen. */
    private fun save(items: List<CountItem>) {
        state.update { it.copy(saving = true, leftOut = null) }
        viewModelScope.launch {
            // Leaving the screen ends this scope, and must not undo a save the user asked for.
            withContext(NonCancellable) {
                val authorId = sessions.session.first()?.let { UUID.fromString(it.userId) }
                if (authorId != null) {
                    val count = StockCountEntity(UUID.randomUUID(), supplierId, authorId, countedAt = clock.instant())
                    counts.saveCount(count, items.mapNotNull { it.toLine(count.id) })
                }
                state.update { it.copy(saving = false, finished = authorId != null) }
            }
        }
    }

    /** Null for a product without units: it is left out, with its note. */
    private fun CountItem.toLine(countId: UUID): StockCountItemEntity? =
        (CountRules.unitsOf(units) as? TypedUnits.Counted)?.let {
            StockCountItemEntity(
                id = UUID.randomUUID(),
                stockCountId = countId,
                productId = productId,
                quantity = it.units,
                note = note?.trim()?.ifEmpty { null },
            )
        }

    @AssistedFactory
    interface Factory {
        fun create(supplierId: UUID): SupplierCountViewModel
    }

    private companion object {
        /** The bound of the server (PushRules): it refuses a longer note, and the count would never leave this phone. */
        const val MAX_NOTE_LENGTH = 2000

        /** The keys of what was typed in the saved state. */
        const val UNITS = "units"
        const val NOTES = "notes"
    }
}
