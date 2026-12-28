package app.beverageinventory.history

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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

/** The Histórico tab, connected to its ViewModel. */
@Composable
fun CountHistoryRoute(onOpen: (UUID) -> Unit, viewModel: CountHistoryViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CountHistoryScreen(state, onOpen)
}

/** Every count, newest first. A tap opens one, to read it. */
@Composable
fun CountHistoryScreen(state: CountHistoryUiState, onOpen: (UUID) -> Unit) {
    val counts = state.counts ?: return
    if (counts.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.history_empty),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
        }
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(counts, key = { it.id.toString() }) { count ->
            HistoryListItem(count, onClick = { onOpen(count.id) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun HistoryListItem(count: HistoryItem, onClick: () -> Unit) {
    val items = pluralStringResource(R.plurals.history_items, count.itemCount, count.itemCount)
    ListItem(
        onClick = onClick,
        supportingContent = {
            Column {
                Text(authorAndTime(count.author, count.time))
                Text(if (count.hasNotes) stringResource(R.string.history_items_with_notes, items) else items)
            }
        },
    ) {
        Text(supplierName(count.supplier))
    }
}

/** Who counted and when, the same in the list and in the detail. */
@Composable
internal fun authorAndTime(author: String?, time: String): String = stringResource(
    R.string.device_queue_author_time,
    author ?: stringResource(R.string.device_queue_unknown_author),
    time,
)

@Composable
internal fun supplierName(name: String?): String = name ?: stringResource(R.string.history_unknown_supplier)
