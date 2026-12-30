package app.beverageinventory.count

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CountDraft
import app.beverageinventory.data.local.CountDraftItemEntity
import app.beverageinventory.data.local.CountDraftRepository
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.LastCount
import app.beverageinventory.data.local.ProductEntity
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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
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
    /** A product to bring into view: the first one whose units were refused at the end. */
    val reveal: UUID? = null,
    /** The next count starts: the list goes back to its first product. */
    val startOver: Boolean = false,
    /** How many products have no units, while the confirmation of an incomplete count is open. */
    val leftOut: Int? = null,
    /** The confirmation of discarding the draft is open. */
    val discarding: Boolean = false,
    /** When the draft started, on the clock of this phone. Null while nothing is typed. */
    val startedAt: String? = null,
    val finalizing: Boolean = false,
    /** The last count was finalized, and nothing was typed for the next one yet. */
    val finalized: Boolean = false,
) {
    /** The products that the search finds. */
    val shown: List<CountItem> = items.filter { NameSearch.matches(it.name, search) }

    /** Something is typed, so there is a draft. An open note with no text is not. */
    val typed: Boolean get() = items.any { it.units.isNotEmpty() || !it.note.isNullOrEmpty() }

    /** A count needs at least one product with something typed: the server refuses an empty one. */
    val canFinalize: Boolean get() = items.any { it.units.isNotBlank() } && !finalizing

    /** Leaves the typed values out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountUiState(loaded=$loaded, items=${items.size}, leftOut=$leftOut, " +
        "discarding=$discarding, finalizing=$finalizing, finalized=$finalized)"
}

/**
 * The draft of a count of the whole stock (#119, #134). It is of the user who
 * opened the screen, and Room keeps every value as it is typed. Finalizing
 * turns it into a report, and the next one starts empty.
 */
@HiltViewModel
class CountViewModel @Inject constructor(
    catalog: CatalogRepository,
    counts: CountRepository,
    private val drafts: CountDraftRepository,
    private val sessions: SessionRepository,
    clock: Clock,
    private val saved: SavedStateHandle,
) : ViewModel() {
    // LANDMINE: one state for the typed text and for what Room says, updated in
    // place. With a combine() of the two, a typed character would come back to
    // its field a moment later, and fast typing would lose some. For the same
    // reason the draft in Room only fills a product that was not on the screen.
    private val state = MutableStateFlow(CountUiState(search = saved.get<String>(SEARCH).orEmpty()))
    val uiState: StateFlow<CountUiState> = state.asStateFlow()

    private val time = dayAndTime(clock)

    /** Whose draft this is, known before the first product shows. */
    private lateinit var authorId: UUID

    init {
        viewModelScope.launch {
            // Without a session the app root shows the login, and this screen closes.
            authorId = UUID.fromString(sessions.session.filterNotNull().first().userId)
            combine(
                catalog.observeEveryProduct(),
                catalog.observeSuppliers(),
                counts.observeLastCounts(),
                drafts.observe(authorId),
                ::show,
            ).collect()
        }
    }

    /** Shows the catalog as it is now, and keeps what was typed for the products that are still there. */
    private fun show(
        products: List<ProductEntity>,
        suppliers: List<SupplierEntity>,
        lastCounts: List<LastCount>,
        draft: CountDraft?,
    ) = state.update {
        val shown = it.items.associateBy(CountItem::productId)
        val supplierNames = suppliers.associate { supplier -> supplier.id to supplier.name }
        val last = lastCounts.associateBy(LastCount::productId)
        val stored = draft?.items.orEmpty().associateBy(CountDraftItemEntity::productId)
        val items = products.map { product ->
            val item = product.toItem(supplierNames[product.supplierId], last[product.id])
            shown[product.id]?.let { old -> item.copy(units = old.units, note = old.note, refused = old.refused) }
                ?: item.copy(units = stored[product.id]?.units.orEmpty(), note = stored[product.id]?.note)
        }
        it.copy(
            loaded = true,
            items = items,
            // What was typed for a deleted product left with it, and may be all there was.
            startedAt = draft?.takeIf { products.any { product -> product.id in stored } }?.let { time.format(draft.draft.startedAt) },
            // An open confirmation is about the products of now, and closes when there is nothing left to confirm.
            leftOut = it.leftOut?.let { items.leftOut() }?.takeIf { left -> left in 1..<items.size },
        ).let { now -> now.copy(discarding = now.discarding && now.typed) }
    }

    private fun List<CountItem>.leftOut(): Int = count { CountRules.unitsOf(it.units) == TypedUnits.Empty }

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

    /** A count being finalized does not change: what is typed then would be in no count, and lost once the next one starts. */
    private fun edit(productId: UUID, change: (CountItem) -> CountItem) {
        if (state.value.finalizing) return
        val item = change(state.value.items.firstOrNull { it.productId == productId } ?: return)
        state.update {
            it.copy(items = it.items.map { old -> if (old.productId == productId) item else old }, finalized = false)
        }
        write { drafts.save(CountDraftItemEntity(authorId, productId, item.units, item.note?.ifEmpty { null })) }
    }

    /** Leaving the tab or the account ends this scope, and must not undo what the user did just before. */
    private fun write(change: suspend () -> Unit) {
        viewModelScope.launch { withContext(NonCancellable) { change() } }
    }

    fun onSearchChange(search: String) {
        saved[SEARCH] = search
        state.update { it.copy(search = search) }
    }

    /** The list went to where the state asked. */
    fun onScrolled() = state.update { it.copy(reveal = null, startOver = false) }

    /** Finalizes the count, or first asks about the products without units. */
    fun onFinalize() {
        val current = state.value
        if (!current.canFinalize) return
        val leftOut = current.items.leftOut()
        when {
            current.items.any { it.cannotBeRead() } -> refuse(current)
            leftOut > 0 -> state.update { it.copy(leftOut = leftOut) }
            else -> finalize(current.items)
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

    fun onAskDiscard() = state.update { it.copy(discarding = it.typed && !it.finalizing) }

    fun onKeepDraft() = state.update { it.copy(discarding = false) }

    fun onDiscard() {
        if (!state.value.discarding) return
        startAgain()
        write { drafts.discard(authorId) }
    }

    /** The screen stays with its tab, so the next count starts on it, with nothing typed. */
    private fun startAgain(finalized: Boolean = false) {
        saved.remove<Any>(SEARCH)
        state.update {
            it.copy(
                items = it.items.map { item -> item.copy(units = "", note = null, refused = false) },
                search = "",
                reveal = null,
                startOver = true,
                discarding = false,
                startedAt = null,
                finalizing = false,
                finalized = finalized,
            )
        }
    }

    fun onDismissIncomplete() = state.update { it.copy(leftOut = null) }

    fun onConfirmIncomplete() {
        val current = state.value
        if (current.leftOut != null && current.canFinalize) finalize(current.items)
    }

    /** Only for the author of the draft: once they are signed out it stays a draft, and the app root shows the login. */
    private fun finalize(items: List<CountItem>) {
        state.update { it.copy(finalizing = true, leftOut = null) }
        write {
            if (sessions.session.first()?.userId == "$authorId") {
                val countId = UUID.randomUUID()
                startAgain(finalized = drafts.finalize(countId, authorId, items.mapNotNull { it.toLine(countId) }))
            } else {
                state.update { it.copy(finalizing = false) }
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

        /** The key of the search in the saved state. It is of the screen, not of the draft. */
        const val SEARCH = "search"
    }
}
