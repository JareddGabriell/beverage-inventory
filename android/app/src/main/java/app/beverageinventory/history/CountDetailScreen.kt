package app.beverageinventory.history

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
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
import app.beverageinventory.ui.theme.AppOutlinedButton
import java.util.UUID

/** The report [countId], connected to its ViewModel. [onEdit] gets the product to correct. */
@Composable
fun CountDetailRoute(
    countId: UUID,
    onEdit: (UUID) -> Unit,
    onAddProduct: () -> Unit,
    viewModel: CountDetailViewModel =
        hiltViewModel<CountDetailViewModel, CountDetailViewModel.Factory> { it.create(countId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    CountDetailScreen(state, onEdit, onAddProduct)
}

/**
 * Whose report it is and if the server has it, its edits, then the units of
 * now and the note of each product. The edits come before the products,
 * because they are few and the products can be the whole stock.
 */
@Composable
fun CountDetailScreen(state: CountDetailUiState, onEdit: (UUID) -> Unit, onAddProduct: () -> Unit) {
    val count = state.count ?: return
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item(key = "count") {
            CountHeader(count)
            HorizontalDivider()
        }
        if (count.edits.isNotEmpty()) {
            item(key = "edits") { SectionTitle(stringResource(R.string.history_edits)) }
            items(count.edits, key = { "edit-${it.id}" }) { edit ->
                ReportEditItem(edit)
                HorizontalDivider()
            }
            item(key = "products") { SectionTitle(stringResource(R.string.history_products)) }
        }
        if (count.canEdit) item(key = "hint") { EditHint(onAddProduct) }
        items(count.products, key = { "product-${it.id}" }) { product ->
            CountedProductItem(product, onClick = if (count.canEdit) ({ onEdit(product.id) }) else null)
            HorizontalDivider()
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

/** What a tap on a product does, and the way to one that the report does not have. */
@Composable
private fun EditHint(onAddProduct: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = stringResource(R.string.history_edit_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AppOutlinedButton(onClick = onAddProduct, modifier = Modifier.padding(top = 12.dp)) {
            Text(stringResource(R.string.history_add_product))
        }
    }
}

@Composable
private fun ReportEditItem(edit: ReportEdit) {
    ListItem(
        supportingContent = {
            Column {
                Text(
                    text = if (edit.oldUnits == null) {
                        stringResource(R.string.history_edit_added, edit.newUnits)
                    } else {
                        stringResource(R.string.history_edit_change, edit.oldUnits, edit.newUnits)
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(stringResource(R.string.history_edit_author_time, authorName(edit.author), edit.time))
                // The one the server has says nothing: it is the usual case.
                if (edit.status != SendStatus.Sent) {
                    SendStatusText(edit.status, rejected = R.string.history_edit_rejected, Modifier.padding(top = 4.dp))
                }
            }
        },
    ) {
        Text(edit.product ?: stringResource(R.string.history_unknown_product))
    }
}

@Composable
private fun CountHeader(count: CountDetail) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = periodText(count.start, count.time),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = authorName(count.author),
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SendStatusText(count.status, rejected = R.string.history_rejected)
    }
}

/** Whether the server has a report or an edit. [rejected] says that it refused it, and the reason comes below. */
@Composable
private fun SendStatusText(status: SendStatus, @StringRes rejected: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        val quiet = MaterialTheme.colorScheme.onSurfaceVariant
        when (status) {
            SendStatus.Sent -> Status(R.drawable.ic_sync_synced, stringResource(R.string.history_sent), quiet)
            SendStatus.Pending -> Status(R.drawable.ic_sync_waiting, stringResource(R.string.history_pending), quiet)
            is SendStatus.Rejected -> {
                val error = MaterialTheme.colorScheme.error
                Status(R.drawable.ic_sync_stuck, stringResource(rejected), error)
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

/** [onClick] is null for who cannot edit the report: nothing then looks or sounds like a button. */
@Composable
private fun CountedProductItem(product: CountedProduct, onClick: (() -> Unit)?) {
    val note: (@Composable () -> Unit)? = product.note?.let { { Text(it) } }
    val units: @Composable () -> Unit = {
        Text(stringResource(R.string.history_units, product.units), style = MaterialTheme.typography.titleMedium)
    }
    val name: @Composable () -> Unit = { Text(product.name ?: stringResource(R.string.history_unknown_product)) }
    if (onClick == null) {
        ListItem(supportingContent = note, trailingContent = units, content = name)
    } else {
        ListItem(onClick = onClick, supportingContent = note, trailingContent = units, content = name)
    }
}
