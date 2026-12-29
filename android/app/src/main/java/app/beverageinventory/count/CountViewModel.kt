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
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.domain.CountRules
import app.beverageinventory.domain.NameSearch
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.TypedUnits
import app.beverageinventory.ui.format.dayAndTime
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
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
    val packageType: PackageType,
    val unitsPerPackage: Int,
    /** The name of its supplier, which tells products of the same name apart. Null while it is not on this phone. */
    val supplier: String? = null,
    /** Null for a product never counted. */
    val lastCount: PreviousCount? = null,
    val units: String = "",
    /** Null until the user adds one. */
    val note: String? = null,
    /** The units could not be read, until the field changes. */
    val refused: Boolean = false,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountItem(productId=$productId, refused=$refused)"
}

data class CountUiState(
    /** False while the products are being read. */
    val loaded: Boolean = false,
    /** Every product, also those the search hides. */
    val items: List<CountItem> = emptyList(),
    /** What was typed to find a product by its name. */
    val search: String = "",
    /** A product to bring into view: the first one whose units were refused at the save. */
    val reveal: UUID? = null,
    /** The next count starts: the list goes back to its first product. */
    val startOver: Boolean = false,
    /** How many products have no units, while the confirmation of an incomplete count is open. */
    val leftOut: Int? = null,
    /** The confirmation of leaving with a count that is not saved is open. */
    val leaving: Boolean = false,
    val saving: Boolean = false,
    /** The last count was saved, and nothing was typed for the next one yet. */
    val saved: Boolean = false,
) {
    /** The products that the search finds. */
    val shown: List<CountItem> = items.filter { NameSearch.matches(it.name, search) }

    /** Something was typed that leaving would lose. */
    val unsaved: Boolean
        get() = !saving && items.any { it.units.isNotBlank() || !it.note.isNullOrBlank() }

    /** A count needs at least one product with something typed: the server refuses an empty one. */
    val canSave: Boolean get() = items.any { it.units.isNotBlank() } && !saving

    /** Leaves the typed values out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountUiState(loaded=$loaded, items=${items.size}, leftOut=$leftOut, " +
        "leaving=$leaving, saving=$saving, saved=$saved)"
}

/** A new count of the whole stock (#119). It is saved once and never edited; the next one starts empty. */
@HiltViewModel
class CountViewModel @Inject constructor(
    catalog: CatalogRepository,
    private val counts: CountRepository,
    private val sessions: SessionRepository,
    private val clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    // LANDMINE: one state for the typed text and for what Room says, updated in
    // place. With a combine() of the two, a typed character would come back to
    // its field a moment later, and fast typing would lose some.
    private val state = MutableStateFlow(CountUiState(search = saved.get<String>(SEARCH).orEmpty()))
    val uiState: StateFlow<CountUiState> = state.asStateFlow()

    private val time = dayAndTime(clock)

    init {
        viewModelScope.launch {
            // Android can keep the typed values while they are being saved, and end the process after it.
            // Typed again, they would be a second count, and a count is never removed.
            val saving = saved.get<String>(SAVING)?.let(UUID::fromString)
            if (saving != null && counts.isStored(saving)) startAgain(countSaved = true)
            combine(catalog.observeEveryProduct(), catalog.observeSuppliers(), counts.observeLastCounts(), ::Triple)
                .collect { (products, suppliers, lastCounts) -> show(products, suppliers, lastCounts) }
        }
    }

    /** Shows the catalog as it is now, and keeps what was typed for the products that are still there. */
    private fun show(
        products: List<ProductEntity>,
        suppliers: List<SupplierEntity>,
        lastCounts: List<LastCount>,
    ) = state.update {
        val shown = it.items.associateBy(CountItem::productId)
        val supplierNames = suppliers.associate { supplier -> supplier.id to supplier.name }
        val last = lastCounts.associateBy(LastCount::productId)
        val items = products.map { product ->
            val item = product.toItem(supplierNames[product.supplierId], last[product.id])
            shown[product.id]?.let { old -> item.copy(units = old.units, note = old.note, refused = old.refused) }
                ?: item.copy(units = savedTexts(UNITS)["${product.id}"].orEmpty(), note = savedTexts(NOTES)["${product.id}"])
        }
        it.copy(
            loaded = true,
            items = items,
            // An open confirmation is about the products of now, and closes when there is nothing left to confirm.
            leftOut = it.leftOut?.let { items.leftOut() }?.takeIf { left -> left in 1..<items.size },
        ).let { now -> now.copy(leaving = now.leaving && now.unsaved) }
    }

    private fun List<CountItem>.leftOut(): Int = count { CountRules.unitsOf(it.units) == TypedUnits.Empty }

    /** What was typed before Android ended the process, by product id. */
    private fun savedTexts(key: String): Map<String, String> = saved.get<HashMap<String, String>>(key).orEmpty()

    private fun ProductEntity.toItem(supplier: String?, last: LastCount?) = CountItem(
        productId = id,
        name = name,
        description = description,
        packageType = packageType,
        unitsPerPackage = unitsPerPackage,
        supplier = supplier,
        lastCount = last?.let { PreviousCount(it.quantity, time.format(it.countedAt)) },
    )

    fun onUnitsChange(productId: UUID, units: String) = edit(productId) { it.copy(units = units, refused = false) }

    /** Adds the units of one package. What cannot be read stays as typed, and its field says so. */
    fun onAddPackage(productId: UUID) = edit(productId) {
        val units = CountRules.plusPackage(it.units, it.unitsPerPackage)
        if (units == null) it.copy(refused = true) else it.copy(units = units.toString(), refused = false)
    }

    fun onAddNote(productId: UUID) = edit(productId) { it.copy(note = it.note.orEmpty()) }

    fun onNoteChange(productId: UUID, note: String) = edit(productId) { it.copy(note = note.take(MAX_NOTE_LENGTH)) }

    /** A count being saved does not change: what is typed then would be in no count, and lost once the next one starts. */
    private fun edit(productId: UUID, change: (CountItem) -> CountItem) {
        if (state.value.saving) return
        state.update {
            it.copy(items = it.items.map { item -> if (item.productId == productId) change(item) else item }, saved = false)
        }
        val items = state.value.items
        saved[UNITS] = items.filter { it.units.isNotEmpty() }.associateTo(HashMap()) { "${it.productId}" to it.units }
        saved[NOTES] = items.filter { it.note != null }.associateTo(HashMap()) { "${it.productId}" to it.note.orEmpty() }
    }

    fun onSearchChange(search: String) {
        saved[SEARCH] = search
        state.update { it.copy(search = search) }
    }

    /** The list went to where the state asked. */
    fun onScrolled() = state.update { it.copy(reveal = null, startOver = false) }

    /** Saves the count, or first asks about the products without units. */
    fun onSave() {
        val current = state.value
        if (!current.canSave) return
        val leftOut = current.items.leftOut()
        when {
            current.items.any { it.cannotBeRead() } -> refuse(current)
            leftOut > 0 -> state.update { it.copy(leftOut = leftOut) }
            else -> save(current.items)
        }
    }

    /** Marks every number that cannot be read, and brings the first one into view, out of the search when that hides one. */
    private fun refuse(current: CountUiState) {
        if (current.items.any { it.cannotBeRead() && it !in current.shown }) onSearchChange("")
        state.update {
            val items = it.items.map { item -> item.copy(refused = item.cannotBeRead()) }
            it.copy(items = items, reveal = items.first(CountItem::refused).productId)
        }
    }

    private fun CountItem.cannotBeRead(): Boolean = CountRules.unitsOf(units) == TypedUnits.Refused

    /** The user goes back: asks first when that would lose something typed. */
    fun onLeave() = state.update { it.copy(leaving = it.unsaved) }

    fun onStay() = state.update { it.copy(leaving = false) }

    fun onDiscard() {
        if (state.value.leaving) startAgain()
    }

    /** The screen stays with its tab, so the next count starts on it, with nothing typed. */
    private fun startAgain(countSaved: Boolean = false) {
        listOf(UNITS, NOTES, SEARCH, SAVING).forEach { saved.remove<Any>(it) }
        state.update {
            it.copy(
                items = it.items.map { item -> item.copy(units = "", note = null, refused = false) },
                search = "",
                reveal = null,
                startOver = true,
                leaving = false,
                saving = false,
                saved = countSaved,
            )
        }
    }

    fun onDismissIncomplete() = state.update { it.copy(leftOut = null) }

    fun onConfirmIncomplete() {
        val current = state.value
        if (current.leftOut != null && current.canSave) save(current.items)
    }

    /** Without a signed-in user nothing is saved, and the app root shows the login. */
    private fun save(items: List<CountItem>) {
        val countId = UUID.randomUUID()
        // Before anything waits: Android can keep the typed values from now on.
        saved[SAVING] = "$countId"
        state.update { it.copy(saving = true, leftOut = null) }
        viewModelScope.launch {
            // Signing out ends this scope, and must not undo a save the user asked for.
            withContext(NonCancellable) {
                val authorId = sessions.session.first()?.let { UUID.fromString(it.userId) }
                if (authorId == null) {
                    state.update { it.copy(saving = false) }
                } else {
                    val count = StockCountEntity(countId, authorId, countedAt = clock.instant())
                    counts.saveCount(count, items.mapNotNull { it.toLine(count.id) })
                    startAgain(countSaved = true)
                }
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

    private companion object {
        /** The bound of the server (PushRules): it refuses a longer note, and the count would never leave this phone. */
        const val MAX_NOTE_LENGTH = 2000

        /** The keys of what was typed in the saved state. */
        const val UNITS = "units"
        const val NOTES = "notes"
        const val SEARCH = "search"

        /** The key of the id of the count being saved. */
        const val SAVING = "saving"
    }
}
