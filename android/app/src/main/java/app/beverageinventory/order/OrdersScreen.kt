package app.beverageinventory.order

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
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
import app.beverageinventory.history.CountHistoryUiState
import app.beverageinventory.history.CountHistoryViewModel
import app.beverageinventory.history.HistoryListItem
import java.util.UUID

/** The Pedidos tab, connected to the counts of the history, which are the same. */
@Composable
fun OrdersRoute(onOpen: (UUID) -> Unit, viewModel: CountHistoryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OrdersScreen(state, onOpen)
}

/** Every count, newest first. A tap starts an order from one. */
@Composable
fun OrdersScreen(state: CountHistoryUiState, onOpen: (UUID) -> Unit) {
    val counts = state.counts ?: return
    if (counts.isEmpty()) {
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
        items(counts, key = { it.id.toString() }) { count ->
            HistoryListItem(count, onClick = { onOpen(count.id) })
            HorizontalDivider()
        }
    }
}
