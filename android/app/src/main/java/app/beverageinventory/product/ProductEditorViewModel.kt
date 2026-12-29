package app.beverageinventory.product

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CatalogSave
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.domain.PackageType
import app.beverageinventory.domain.ProductNumbers
import app.beverageinventory.domain.ProductProblem
import app.beverageinventory.domain.ProductRules
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProductEditorUiState(
    /** Whether the product is on this device already: only then can it be deleted. */
    val exists: Boolean = false,
    /** The product is being read; the fields wait for it. */
    val loading: Boolean = false,
    val name: String = "",
    val description: String = "",
    val unitsPerPackage: String = "",
    val minimum: String = "",
    val target: String = "",
    /** What the last attempt to save found in the numbers, until the field changes. */
    val problems: Set<ProductProblem> = emptySet(),
    /** A save or a delete is being written. */
    val writing: Boolean = false,
    /** The confirmation of the delete is open. */
    val confirmingDelete: Boolean = false,
    /** The last attempt to save found that another phone deleted the product. Nothing was saved, and nothing can be. */
    val productDeleted: Boolean = false,
    /** The same, for the supplier of the product. */
    val supplierDeleted: Boolean = false,
    /** Nothing is left to do here: the screen closes. */
    val finished: Boolean = false,
) {
    val canSave: Boolean
        get() = name.isNotBlank() && !loading && !writing && !productDeleted && !supplierDeleted && !finished

    /** Leaves the typed values out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "ProductEditorUiState(exists=$exists, loading=$loading, " +
        "problems=$problems, writing=$writing, confirmingDelete=$confirmingDelete, " +
        "productDeleted=$productDeleted, supplierDeleted=$supplierDeleted, finished=$finished)"
}

/** Creates a product of a supplier, or edits the one with the id it gets. For the manager only. */
@HiltViewModel(assistedFactory = ProductEditorViewModel.Factory::class)
class ProductEditorViewModel @AssistedInject constructor(
    @Assisted("supplierId") private val supplierId: UUID,
    @Assisted("productId") existingId: UUID?,
    private val catalog: CatalogRepository,
    private val sessions: SessionRepository,
    private val clock: Clock,
) : ViewModel() {
    // The app generates the id of a new product (offline-sync.md), once, so
    // saving again cannot make a second one.
    private val id = existingId ?: UUID.randomUUID()

    /** The stored type, for as long as the editor has no field for it (#120). */
    private var storedType: PackageType? = null

    private val state = MutableStateFlow(ProductEditorUiState(exists = existingId != null, loading = existingId != null))
    val uiState: StateFlow<ProductEditorUiState> = state.asStateFlow()

    init {
        if (existingId != null) viewModelScope.launch { load() }
    }

    private fun packageTypeFor(units: Int): PackageType =
        storedType?.takeIf { it.holds(units) } ?: PackageType.defaultFor(units)

    private suspend fun load() {
        val product = catalog.product(id)
        storedType = product?.packageType
        state.update {
            // Gone: another phone deleted it.
            if (product == null) return@update it.copy(finished = true)
            it.copy(
                loading = false,
                name = product.name,
                description = product.description.orEmpty(),
                unitsPerPackage = product.unitsPerPackage.toString(),
                minimum = product.minStock?.toString().orEmpty(),
                target = product.targetStock?.toString().orEmpty(),
            )
        }
    }

    fun onNameChange(name: String) = state.update { it.copy(name = name.take(MAX_NAME_LENGTH)) }

    fun onDescriptionChange(description: String) =
        state.update { it.copy(description = description.take(MAX_DESCRIPTION_LENGTH)) }

    fun onUnitsPerPackageChange(units: String) = state.update {
        it.copy(unitsPerPackage = units, problems = it.problems - ProductProblem.UnitsPerPackageInvalid)
    }

    fun onMinimumChange(minimum: String) = state.update {
        it.copy(minimum = minimum, problems = it.problems - PAIR_PROBLEMS - ProductProblem.MinimumInvalid)
    }

    fun onTargetChange(target: String) = state.update {
        it.copy(target = target, problems = it.problems - PAIR_PROBLEMS - ProductProblem.TargetInvalid)
    }

    fun onSave() {
        val current = state.value
        if (!current.canSave) return
        when (val numbers = ProductRules.numbersOf(current.unitsPerPackage, current.minimum, current.target)) {
            is ProductNumbers.Refused -> state.update { it.copy(problems = numbers.problems) }
            is ProductNumbers.Valid -> {
                val product = ProductEntity(
                    id = id,
                    supplierId = supplierId,
                    name = current.name.trim(),
                    description = current.description.trim().ifEmpty { null },
                    packageType = packageTypeFor(numbers.unitsPerPackage),
                    unitsPerPackage = numbers.unitsPerPackage,
                    minStock = numbers.stockLevels?.minimum,
                    targetStock = numbers.stockLevels?.target,
                    updatedAt = clock.instant(),
                    deletedAt = null,
                )
                write { managerId -> catalog.saveProduct(product, authorId = managerId) }
            }
        }
    }

    fun onDelete() = state.update { it.copy(confirmingDelete = it.exists && !it.loading && !it.writing) }

    fun onDismissDelete() = state.update { it.copy(confirmingDelete = false) }

    fun onConfirmDelete() {
        if (!state.value.confirmingDelete) return
        write { managerId ->
            // Already deleted by another phone is as good: nothing is left to do.
            catalog.deleteProduct(id, deletedAt = clock.instant(), authorId = managerId)
            CatalogSave.Saved
        }
    }

    /**
     * Runs [change] with the id of the signed-in user, then finishes, unless
     * the product is gone. Without a user, the app root leaves this screen.
     */
    private fun write(change: suspend (managerId: UUID) -> CatalogSave) {
        state.update { it.copy(writing = true, confirmingDelete = false) }
        viewModelScope.launch {
            val session = sessions.session.first()
            val result = session?.let { change(UUID.fromString(it.userId)) }
            state.update {
                val gone = result == CatalogSave.ProductDeleted || result == CatalogSave.SupplierDeleted
                it.copy(
                    exists = it.exists && !gone,
                    writing = false,
                    finished = result == CatalogSave.Saved,
                    productDeleted = result == CatalogSave.ProductDeleted,
                    supplierDeleted = result == CatalogSave.SupplierDeleted,
                )
            }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(@Assisted("supplierId") supplierId: UUID, @Assisted("productId") existingId: UUID?): ProductEditorViewModel
    }

    private companion object {
        /** The bounds of the server (PushRules): it refuses a longer text, and the change would never leave this phone. */
        const val MAX_NAME_LENGTH = 200
        const val MAX_DESCRIPTION_LENGTH = 2000

        /** They are about the two stock levels together, so a change of either makes them old. */
        val PAIR_PROBLEMS =
            setOf(ProductProblem.MinimumMissing, ProductProblem.TargetMissing, ProductProblem.MinimumAboveTarget)
    }
}
