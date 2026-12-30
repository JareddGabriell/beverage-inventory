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

/** Every report, newest first. A tap opens one. */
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

/** A report in a list: when it was made, by whom, how many products it has and whether it was edited. */
@Composable
internal fun HistoryListItem(count: HistoryItem, onClick: () -> Unit) {
    val items = pluralStringResource(R.plurals.history_items, count.itemCount, count.itemCount)
    ListItem(
        onClick = onClick,
        supportingContent = {
            Column {
                Text(authorName(count.author))
                Text(if (count.hasNotes) stringResource(R.string.history_items_with_notes, items) else items)
                if (count.edited) {
                    Text(
                        text = stringResource(R.string.history_edited),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
    ) {
        Text(periodText(count.start, count.time))
    }
}

/** When a report started and ended, the same in the list and in the detail. */
@Composable
internal fun periodText(start: String?, end: String): String =
    if (start == null) end else stringResource(R.string.history_period, start, end)

/** Who counted, the same in the list and in the detail. */
@Composable
internal fun authorName(author: String?): String = author ?: stringResource(R.string.device_queue_unknown_author)
