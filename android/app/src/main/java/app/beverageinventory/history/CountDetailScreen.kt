package app.beverageinventory.history

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.queue.rejectionText
import java.util.UUID

/** The count [countId], connected to its ViewModel. */
@Composable
fun CountDetailRoute(
    countId: UUID,
    viewModel: CountDetailViewModel =
        hiltViewModel<CountDetailViewModel, CountDetailViewModel.Factory> { it.create(countId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CountDetailScreen(state)
}

/** Whose count it is and if the server has it, then the units and the note of each product. Nothing can be edited. */
@Composable
fun CountDetailScreen(state: CountDetailUiState) {
    val count = state.count ?: return
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "count") {
            CountHeader(count)
            HorizontalDivider()
        }
        items(count.products, key = { it.id.toString() }) { product ->
            CountedProductItem(product)
            HorizontalDivider()
        }
    }
}

@Composable
private fun CountHeader(count: CountDetail) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = count.time,
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = authorName(count.author),
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        when (val status = count.status) {
            SendStatus.Sent -> Status(R.drawable.ic_sync_synced, stringResource(R.string.history_sent), quiet)
            SendStatus.Pending -> Status(R.drawable.ic_sync_waiting, stringResource(R.string.history_pending), quiet)
            is SendStatus.Rejected -> {
                val error = MaterialTheme.colorScheme.error
                Status(R.drawable.ic_sync_stuck, stringResource(R.string.history_rejected), error)
                Text(
                    text = stringResource(rejectionText(status.reason)),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = error,
                )
            }
        }
    }
}

/** What happened to something: an [icon] and its [text]. */
@Composable
internal fun Status(@DrawableRes icon: Int, text: String, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), contentDescription = null, tint = color)
        Text(text = text, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun CountedProductItem(product: CountedProduct) {
    val note: (@Composable () -> Unit)? = product.note?.let { { Text(it) } }
    ListItem(
        supportingContent = note,
        trailingContent = {
            Text(stringResource(R.string.history_units, product.units), style = MaterialTheme.typography.titleMedium)
        },
    ) {
        Text(product.name ?: stringResource(R.string.history_unknown_product))
    }
}
