package app.beverageinventory.supplier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.domain.SupplierRules
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** A supplier as the list shows it. */
data class SupplierItem(val id: UUID, val name: String, val whatsapp: String?, val notes: String?) {
    /** Leaves the texts out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "SupplierItem(id=$id)"
}

/** [suppliers] is null while the list is being read. */
data class SuppliersUiState(val suppliers: List<SupplierItem>? = null)

/** The supplier list, as it is on this device. */
@HiltViewModel
class SuppliersViewModel @Inject constructor(catalog: CatalogRepository) : ViewModel() {
    val uiState: StateFlow<SuppliersUiState> = catalog.observeSuppliers()
        .map { suppliers -> SuppliersUiState(suppliers.map { it.toItem() }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), SuppliersUiState())

    private fun SupplierEntity.toItem() =
        SupplierItem(id, name, whatsapp?.let { SupplierRules.formattedWhatsapp(it) }, notes)

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
