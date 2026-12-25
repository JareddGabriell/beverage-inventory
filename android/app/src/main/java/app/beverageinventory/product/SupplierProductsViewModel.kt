package app.beverageinventory.product

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.domain.StockLevels
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.supplier.toItem
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** A product as the list shows it. */
data class ProductItem(
    val id: UUID,
    val name: String,
    val description: String?,
    val unitsPerPackage: Int,
    val stockLevels: StockLevels?,
) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "ProductItem(id=$id)"
}

data class SupplierProductsUiState(
    /** Null while the supplier is being read. */
    val supplier: SupplierItem? = null,
    val products: List<ProductItem> = emptyList(),
    /** The supplier was deleted, here or on another phone: the screen closes. */
    val gone: Boolean = false,
)

/** The products of one supplier, as they are on this device. */
@HiltViewModel(assistedFactory = SupplierProductsViewModel.Factory::class)
class SupplierProductsViewModel @AssistedInject constructor(
    @Assisted supplierId: UUID,
    catalog: CatalogRepository,
) : ViewModel() {
    val uiState: StateFlow<SupplierProductsUiState> =
        combine(catalog.observeSupplier(supplierId), catalog.observeProducts(supplierId)) { supplier, products ->
            SupplierProductsUiState(supplier?.toItem(), products.map { it.toItem() }, gone = supplier == null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SupplierProductsUiState())

    private fun ProductEntity.toItem() =
        ProductItem(id, name, description, unitsPerPackage, stockLevelsOf(minStock, targetStock))

    private fun stockLevelsOf(minimum: Int?, target: Int?): StockLevels? =
        if (minimum != null && target != null) StockLevels(minimum, target) else null

    @AssistedFactory
    interface Factory {
        fun create(supplierId: UUID): SupplierProductsViewModel
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
