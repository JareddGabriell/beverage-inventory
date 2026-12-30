package app.beverageinventory.history

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CountLine
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.RecordedCount
import app.beverageinventory.domain.NameSearch
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A product of the catalog that a report does not have. */
data class LeftOutProduct(
    val id: UUID,
    val name: String,
    /** The name of its supplier, which tells products of the same name apart. Null while it is not on this phone. */
    val supplier: String?,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "LeftOutProduct(id=$id)"
}

/** [products] is null while they are being read. */
data class AddProductUiState(
    val products: List<LeftOutProduct>? = null,
    /** What was typed to find a product by its name. */
    val search: String = "",
    /** The report cannot be edited any more: the screen closes. */
    val finished: Boolean = false,
) {
    /** The products that the search finds. */
    val shown: List<LeftOutProduct> = products.orEmpty().filter { NameSearch.matches(it.name, search) }

    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "AddProductUiState(products=${products?.size}, finished=$finished)"
}

/** The products that a report left out, to add one with an edit (#135). */
@HiltViewModel(assistedFactory = AddProductViewModel.Factory::class)
class AddProductViewModel @AssistedInject constructor(
    @Assisted countId: UUID,
    history: CountHistoryRepository,
    catalog: CatalogRepository,
    private val saved: SavedStateHandle,
) : ViewModel() {
    private val state = MutableStateFlow(AddProductUiState(search = saved.get<String>(SEARCH).orEmpty()))
    val uiState: StateFlow<AddProductUiState> = state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(history.observeCount(countId), catalog.observeEveryProduct(), catalog.observeSuppliers(), ::show).collect {}
        }
    }

    /** LANDMINE: updated in place, like the count (CountViewModel), so fast typing in the search loses nothing. */
    private fun show(count: RecordedCount?, products: List<ProductEntity>, suppliers: List<SupplierEntity>) = state.update {
        val inReport = count?.lines.orEmpty().mapTo(HashSet(), CountLine::productId)
        val supplierNames = suppliers.associate { supplier -> supplier.id to supplier.name }
        it.copy(
            products = products.filter { product -> product.id !in inReport }
                .map { product -> LeftOutProduct(product.id, product.name, supplierNames[product.supplierId]) },
            finished = count?.canBeEdited != true,
        )
    }

    fun onSearchChange(search: String) {
        saved[SEARCH] = search
        state.update { it.copy(search = search) }
    }

    @AssistedFactory
    interface Factory {
        fun create(countId: UUID): AddProductViewModel
    }

    private companion object {
        /** The key of the search in the saved state. */
        const val SEARCH = "search"
    }
}
