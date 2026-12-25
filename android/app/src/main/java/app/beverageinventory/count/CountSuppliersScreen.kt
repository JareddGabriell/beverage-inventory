package app.beverageinventory.count

import androidx.compose.foundation.layout.Box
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
import app.beverageinventory.supplier.SuppliersUiState
import app.beverageinventory.supplier.SuppliersViewModel
import java.util.UUID

/** The Contar tab, connected to the supplier list. */
@Composable
fun CountSuppliersRoute(onOpen: (UUID) -> Unit, viewModel: SuppliersViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CountSuppliersScreen(state, onOpen)
}

/** The suppliers by name. A count is of one supplier, and a tap starts it. */
@Composable
fun CountSuppliersScreen(state: SuppliersUiState, onOpen: (UUID) -> Unit) {
    val suppliers = state.suppliers ?: return
    if (suppliers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.count_no_suppliers),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                text = stringResource(R.string.count_pick_supplier),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(suppliers, key = { it.id.toString() }) { supplier ->
            ListItem(onClick = { onOpen(supplier.id) }) { Text(supplier.name) }
            HorizontalDivider()
        }
    }
}
