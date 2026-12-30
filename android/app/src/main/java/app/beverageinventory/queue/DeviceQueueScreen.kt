package app.beverageinventory.queue

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R

/** The queue of this device, connected to its ViewModel. */
@Composable
fun DeviceQueueRoute(viewModel: DeviceQueueViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DeviceQueueScreen(state)
}

/**
 * The queue of this device, read-only (#62): what waits to be sent, what the
 * server rejected with its reason, and, above them, a pull that is stuck.
 * Nothing leaves the queue from here.
 */
@Composable
fun DeviceQueueScreen(state: DeviceQueueUiState) {
    val pending = state.pending ?: return
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        state.notReceivingSince?.let { since -> item(key = "not-receiving") { NotReceivingNotice(since) } }
        if (pending.isEmpty() && state.rejected.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = stringResource(R.string.device_queue_empty),
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        section(R.string.device_queue_pending, hint = null, pending)
        section(R.string.device_queue_rejected, hint = R.string.device_queue_rejected_hint, state.rejected)
    }
}

private fun LazyListScope.section(@StringRes title: Int, @StringRes hint: Int?, items: List<QueueItem>) {
    if (items.isEmpty()) return
    item(key = "title-$title") {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(title),
                modifier = Modifier.semantics { heading() },
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleSmall,
            )
            hint?.let {
                Text(
                    text = stringResource(it),
                    modifier = Modifier.padding(top = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    items(items, key = { "item-${it.id}" }) { item ->
        QueueListItem(item)
        HorizontalDivider()
    }
}

@Composable
private fun QueueListItem(item: QueueItem) {
    ListItem(
        overlineContent = { Text(stringResource(item.kind.label)) },
        supportingContent = {
            Column {
                Text(
                    stringResource(
                        R.string.device_queue_author_time,
                        item.author ?: stringResource(R.string.device_queue_unknown_author),
                        item.time,
                    ),
                )
                item.rejectionReason?.let { reason ->
                    Text(
                        text = stringResource(rejectionText(reason)),
                        modifier = Modifier.padding(top = 4.dp),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    ) {
        Text(
            when {
                item.name != null -> item.name
                // A count is of the whole stock, so it has no name of its own.
                item.kind == QueueItemKind.Count -> stringResource(R.string.queue_count_name)
                // The header of the order message is the only setting (#133).
                item.kind == QueueItemKind.Settings -> stringResource(R.string.queue_settings_name)
                // A change this build cannot read, or a name this phone does not have.
                else -> stringResource(R.string.device_queue_unknown_name)
            },
        )
    }
}

@Composable
private fun NotReceivingNotice(since: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(painterResource(R.drawable.ic_sync_stuck), contentDescription = null)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.device_queue_not_receiving_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = stringResource(R.string.device_queue_not_receiving_message, since),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@get:StringRes
private val QueueItemKind.label: Int
    get() = when (this) {
        QueueItemKind.Count -> R.string.queue_kind_count
        QueueItemKind.CountEdit -> R.string.queue_kind_count_edit
        QueueItemKind.Order -> R.string.queue_kind_order
        QueueItemKind.Settings -> R.string.queue_kind_settings
        QueueItemKind.Supplier -> R.string.queue_kind_supplier
        QueueItemKind.SupplierDeletion -> R.string.queue_kind_supplier_deletion
        QueueItemKind.Product -> R.string.queue_kind_product
        QueueItemKind.ProductDeletion -> R.string.queue_kind_product_deletion
    }

/**
 * The text of a reason of the server (PushReason, never renamed there). A
 * reason that a later server adds gets the general text.
 */
@StringRes
internal fun rejectionText(reason: String): Int = when (reason) {
    "STAFF_CANNOT_EDIT_CATALOG" -> R.string.rejection_staff_cannot_edit_catalog
    "STAFF_CANNOT_CHANGE_SETTINGS" -> R.string.rejection_staff_cannot_change_settings
    "STAFF_CANNOT_ORDER" -> R.string.rejection_staff_cannot_order
    "ONLY_AUTHOR_OR_MANAGER_EDITS" -> R.string.rejection_only_author_or_manager_edits
    "SENT_BY_SOMEONE_ELSE" -> R.string.rejection_sent_by_someone_else
    "STARTED_AFTER_END" -> R.string.rejection_started_after_end
    "TEXT_REQUIRED" -> R.string.rejection_text_required
    "PACKAGES_BELOW_ONE" -> R.string.rejection_packages_below_one
    "UNKNOWN_COUNT" -> R.string.rejection_unknown_count
    "MALFORMED_ITEM" -> R.string.rejection_malformed_item
    "UPDATED_AT_IN_FUTURE", "DELETED_AT_IN_FUTURE", "COUNTED_AT_IN_FUTURE", "EDITED_AT_IN_FUTURE", "ORDERED_AT_IN_FUTURE" ->
        R.string.rejection_time_in_future
    "NAME_REQUIRED" -> R.string.rejection_name_required
    "TEXT_TOO_LONG" -> R.string.rejection_text_too_long
    "UNITS_PER_PACKAGE_BELOW_ONE" -> R.string.rejection_units_per_package_below_one
    "UNIT_HOLDS_ONE" -> R.string.rejection_unit_holds_one
    "STOCK_PAIR_INCOMPLETE" -> R.string.rejection_stock_pair_incomplete
    "MIN_STOCK_NEGATIVE" -> R.string.rejection_min_stock_negative
    "MIN_STOCK_ABOVE_TARGET" -> R.string.rejection_min_stock_above_target
    "UNKNOWN_SUPPLIER" -> R.string.rejection_unknown_supplier
    "SUPPLIER_DELETED" -> R.string.rejection_supplier_deleted
    "NO_ITEMS" -> R.string.rejection_no_items
    "QUANTITY_NEGATIVE" -> R.string.rejection_quantity_negative
    "PRODUCT_REPEATED" -> R.string.rejection_product_repeated
    "UNKNOWN_AUTHOR" -> R.string.rejection_unknown_author
    "UNKNOWN_PRODUCT" -> R.string.rejection_unknown_product
    "PRODUCT_OF_ANOTHER_SUPPLIER" -> R.string.rejection_product_of_another_supplier
    "ITEM_ID_IN_USE" -> R.string.rejection_item_id_in_use
    else -> R.string.rejection_other
}
