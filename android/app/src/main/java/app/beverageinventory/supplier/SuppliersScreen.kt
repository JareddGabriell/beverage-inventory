package app.beverageinventory.supplier

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.ui.list.ADD_BUTTON_SPACE
import app.beverageinventory.ui.list.AddButton
import java.util.UUID

/** The Fornecedores tab, connected to its ViewModel. */
@Composable
fun SuppliersRoute(
    isManager: Boolean,
    onNew: () -> Unit,
    onOpen: (UUID) -> Unit,
    viewModel: SuppliersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SuppliersScreen(state, isManager, onNew, onOpen)
}

/** The suppliers by name. A tap opens the products of one; only the manager adds suppliers. */
@Composable
fun SuppliersScreen(state: SuppliersUiState, isManager: Boolean, onNew: () -> Unit, onOpen: (UUID) -> Unit) {
    val suppliers = state.suppliers ?: return
    Box(modifier = Modifier.fillMaxSize()) {
        if (suppliers.isEmpty()) {
            Text(
                text = stringResource(if (isManager) R.string.suppliers_empty_manager else R.string.suppliers_empty_staff),
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (isManager) ADD_BUTTON_SPACE else 0.dp),
        ) {
            items(suppliers, key = { it.id.toString() }) { supplier ->
                SupplierListItem(supplier, onClick = { onOpen(supplier.id) })
                HorizontalDivider()
            }
        }
        if (isManager) {
            AddButton(
                text = stringResource(R.string.supplier_new),
                onClick = onNew,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
private fun SupplierListItem(supplier: SupplierItem, onClick: () -> Unit) {
    val details = listOfNotNull(supplier.whatsapp, supplier.notes)
    val supporting: (@Composable () -> Unit)? =
        if (details.isEmpty()) null else ({ Column { details.forEach { Text(it) } } })
    ListItem(onClick = onClick, supportingContent = supporting) { Text(supplier.name) }
}
