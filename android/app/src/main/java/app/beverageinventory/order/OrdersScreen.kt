package app.beverageinventory.order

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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import java.util.UUID

/** The Pedidos tab, connected to its ViewModel. */
@Composable
fun OrdersRoute(onOpen: (UUID) -> Unit, viewModel: OrdersViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OrdersScreen(state, onOpen)
}

/** The suppliers with something to order, by name. A tap opens the review of the order. */
@Composable
fun OrdersScreen(state: OrdersUiState, onOpen: (UUID) -> Unit) {
    val orders = state.orders ?: return
    if (orders.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.orders_empty),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Text(
                text = stringResource(R.string.orders_intro),
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(orders, key = { it.supplierId.toString() }) { order ->
            ListItem(
                onClick = { onOpen(order.supplierId) },
                supportingContent = {
                    Text(pluralStringResource(R.plurals.orders_products, order.products, order.products))
                },
            ) {
                Text(order.supplier)
            }
            HorizontalDivider()
        }
    }
}
