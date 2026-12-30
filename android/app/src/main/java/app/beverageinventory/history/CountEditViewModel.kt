package app.beverageinventory.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.StockCountEditEntity
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.RecordedCount
import app.beverageinventory.domain.CountRules
import app.beverageinventory.domain.TypedUnits
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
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

data class CountEditUiState(
    /** False while the report is being read. */
    val loaded: Boolean = false,
    /** Null when this phone does not know the product. */
    val product: String? = null,
    /** The units of now, or null for a product that the report does not have. */
    val current: Int? = null,
    /** What was typed. It starts empty, so a save without typing cannot undo the edit of another phone. */
    val units: String = "",
    /** The units could not be read, until the field changes. */
    val refused: Boolean = false,
    /** The server refused the report meanwhile, so nothing can be saved. */
    val reportRefused: Boolean = false,
    /** Another phone deleted the product before it was in the report, so nothing can be saved. */
    val productDeleted: Boolean = false,
    val saving: Boolean = false,
    /** Nothing is left to do here: the screen closes. */
    val finished: Boolean = false,
) {
    val canSave: Boolean get() = loaded && units.isNotBlank() && !reportRefused && !productDeleted && !saving && !finished

    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "CountEditUiState(loaded=$loaded, refused=$refused, " +
        "reportRefused=$reportRefused, productDeleted=$productDeleted, saving=$saving, finished=$finished)"
}

/** The edit of the units of one product in a report, which can be one that the report left out (#135). */
@HiltViewModel(assistedFactory = CountEditViewModel.Factory::class)
class CountEditViewModel @AssistedInject constructor(
    @Assisted("countId") private val countId: UUID,
    @Assisted("productId") private val productId: UUID,
    history: CountHistoryRepository,
    catalog: CatalogRepository,
    private val counts: CountRepository,
    private val sessions: SessionRepository,
    private val clock: Clock,
) : ViewModel() {
    private val state = MutableStateFlow(CountEditUiState())
    val uiState: StateFlow<CountEditUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(history.observeCount(countId), catalog.observeEveryProduct(), ::show).collect {}
        }
    }

    /**
     * Shows the report as it is now, and keeps what was typed. LANDMINE:
     * updated in place, like the count (CountViewModel): a typed character
     * that came back through a combine() would be lost in fast typing.
     */
    private fun show(count: RecordedCount?, products: List<ProductEntity>) = state.update {
        val line = count?.lines?.find { line -> line.productId == productId }
        val product = line?.product ?: products.find { product -> product.id == productId }
        it.copy(
            loaded = true,
            // A product deleted meanwhile keeps its name, next to the reason.
            product = product?.name ?: it.product,
            current = line?.quantity,
            reportRefused = count?.canBeEdited == false,
            // One that the report has can be corrected, also when it was deleted or this phone does not know it.
            productDeleted = line == null && product == null,
            finished = it.finished || (count?.isTheirs != true && !it.saving),
        )
    }

    fun onUnitsChange(units: String) = state.update { if (it.saving) it else it.copy(units = units, refused = false) }

    fun onSave() {
        val current = state.value
        if (!current.canSave) return
        when (val typed = CountRules.unitsOf(current.units)) {
            is TypedUnits.Counted -> save(old = current.current, new = typed.units)
            TypedUnits.Empty, TypedUnits.Refused -> state.update { it.copy(refused = true) }
        }
    }

    /** [old] is what the user saw. The same units change nothing, so they are not recorded. */
    private fun save(old: Int?, new: Int) {
        if (old == new) {
            state.update { it.copy(finished = true) }
            return
        }
        state.update { it.copy(saving = true) }
        viewModelScope.launch {
            // Going back ends this scope, and must not undo a save the user asked for.
            withContext(NonCancellable) {
                // Without a signed-in user nothing is saved, and the app root shows the login.
                val authorId = sessions.session.first()?.let { UUID.fromString(it.userId) }
                if (authorId != null) {
                    counts.saveEdit(StockCountEditEntity(UUID.randomUUID(), countId, productId, authorId, old, new, clock.instant()))
                }
                state.update { it.copy(saving = false, finished = authorId != null) }
            }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(@Assisted("countId") countId: UUID, @Assisted("productId") productId: UUID): CountEditViewModel
    }
}
