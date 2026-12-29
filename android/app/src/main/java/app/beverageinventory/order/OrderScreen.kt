package app.beverageinventory.order

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.domain.PackageType
import app.beverageinventory.product.packageText
import app.beverageinventory.ui.form.DiscardDialog
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import java.util.UUID

/** What the manager does in an order. */
class OrderActions(
    val onPackagesChange: (UUID, String) -> Unit = { _, _ -> },
    val onReview: () -> Unit = {},
    val onScrolled: () -> Unit = {},
    val onMessageChange: (UUID, String) -> Unit = { _, _ -> },
    val onRebuildMessage: (UUID) -> Unit = {},
    val onSend: (UUID) -> Unit = {},
    val onCopy: (UUID) -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onStay: () -> Unit = {},
)

/**
 * The order from the count [countId], connected to its ViewModel. [onLeave]
 * goes back once the manager discarded what was typed.
 */
@Composable
fun OrderRoute(
    countId: UUID,
    onLeave: () -> Unit,
    viewModel: OrderViewModel = hiltViewModel<OrderViewModel, OrderViewModel.Factory> { it.create(countId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is OrderEffect.OpenWhatsApp ->
                    if (context.openWhatsApp(effect.link)) {
                        viewModel.onOpened(effect.supplierId)
                    } else {
                        viewModel.onCannotOpen(effect.supplierId)
                    }
                is OrderEffect.Copy -> context.copyMessage(effect.text)
            }
        }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose {}
    }
    // The back arrow of the bar goes through it too (TabNavigation.close).
    BackHandler(enabled = state.canReview, onBack = viewModel::onLeave)
    BackHandler(enabled = state.reviewing, onBack = viewModel::onBackToPackages)
    OrderScreen(
        state = state,
        actions = OrderActions(
            onPackagesChange = viewModel::onPackagesChange,
            onReview = viewModel::onReview,
            onScrolled = viewModel::onScrolled,
            onMessageChange = viewModel::onMessageChange,
            onRebuildMessage = viewModel::onRebuildMessage,
            onSend = viewModel::onSend,
            onCopy = viewModel::onCopy,
            onDiscard = {
                viewModel.onStay()
                onLeave()
            },
            onStay = viewModel::onStay,
        ),
    )
}

/** The products of the count with the packages to order, then the review of the messages. */
@Composable
fun OrderScreen(state: OrderUiState, actions: OrderActions) {
    if (!state.loaded) return
    // Out of the step, so that back from the review finds the products where they were.
    val products = rememberLazyListState()
    if (state.reviewing) OrderReview(state.messages, state.withdrawn, actions) else OrderPackages(state, products, actions)
    if (state.leaving) DiscardOrderDialog(onConfirm = actions.onDiscard, onDismiss = actions.onStay)
}

/** Each product with what was counted and the field of its packages, then the button of the review. */
@Composable
private fun OrderPackages(state: OrderUiState, list: LazyListState, actions: OrderActions) {
    val focus = LocalFocusManager.current
    LaunchedEffect(state.reveal) {
        val index = state.lines.indexOfFirst { it.productId == state.reveal }
        if (index < 0) return@LaunchedEffect
        // Otherwise the keyboard would go on typing in the product the list leaves.
        focus.clearFocus()
        list.scrollToItem(index)
        actions.onScrolled()
    }
    val last = state.lines.lastOrNull { it.obstacle == null }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            // The keyboard shrinks the list, which then scrolls the field being
            // typed in above it (edge-to-edge skill, IME section).
            .fitInside(WindowInsetsRulers.Ime.current),
        state = list,
    ) {
        items(state.lines, key = { it.productId.toString() }) { line ->
            ProductOrder(line, isLast = line == last, onChange = { actions.onPackagesChange(line.productId, it) })
            HorizontalDivider()
        }
        item(key = "review") { ReviewOrder(state, actions.onReview) }
    }
}

@Composable
private fun ProductOrder(line: OrderLine, isLast: Boolean, onChange: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(
            text = line.name ?: stringResource(R.string.history_unknown_product),
            modifier = Modifier.semantics { heading() },
            style = MaterialTheme.typography.titleMedium,
        )
        line.supplier?.let {
            Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = line.soldAs?.let { stringResource(R.string.order_counted_sold_as, line.countedUnits, packageText(it.type, it.units)) }
                ?: stringResource(R.string.order_counted, line.countedUnits),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (line.obstacle == null && line.soldAs != null) {
            PackagesField(line, line.soldAs.type, onChange, if (isLast) ImeAction.Done else ImeAction.Next)
        } else {
            line.obstacle?.let {
                Text(
                    text = stringResource(it.text),
                    modifier = Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@get:StringRes
private val OrderObstacle.text: Int
    get() = when (this) {
        OrderObstacle.ProductDeleted -> R.string.order_product_deleted
        OrderObstacle.SupplierDeleted -> R.string.order_supplier_deleted
        OrderObstacle.ProductUnknown -> R.string.order_product_unknown
        OrderObstacle.SupplierUnknown -> R.string.order_supplier_unknown
    }

/** What the field of a product counts. */
@get:StringRes
private val PackageType.plural: Int
    get() = when (this) {
        PackageType.BOX -> R.string.order_boxes
        PackageType.BUNDLE -> R.string.order_bundles
        PackageType.CRATE -> R.string.order_crates
        PackageType.UNIT -> R.string.order_units
    }

@Composable
private fun PackagesField(line: OrderLine, type: PackageType, onChange: (String) -> Unit, imeAction: ImeAction) {
    // The refusal comes from a button, so a screen reader has to be told.
    val refusal: (@Composable () -> Unit)? = if (line.refused) {
        { Text(stringResource(R.string.order_packages_refused), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    } else {
        null
    }
    OutlinedTextField(
        value = line.packages,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        label = { Text(stringResource(type.plural)) },
        supportingText = refusal,
        isError = line.refused,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    )
}

/** The refused field can be far up in the list, so the button says that there is one. */
@Composable
private fun ReviewOrder(state: OrderUiState, onReview: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
        if (state.lines.any { it.refused }) {
            FormError(stringResource(R.string.order_refused), Modifier.padding(bottom = 16.dp))
        }
        // With something to order, the review says it.
        if (!state.canReview && state.withdrawn.isNotEmpty()) {
            WithdrawnSuppliers(state.withdrawn)
            Spacer(Modifier.height(16.dp))
        }
        AppButton(onClick = onReview, modifier = Modifier.fillMaxWidth(), enabled = state.canReview) {
            Text(stringResource(R.string.order_review))
        }
    }
}

/** Asks before going back loses the packages: the order is not stored. */
@Composable
internal fun DiscardOrderDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DiscardDialog(
        title = stringResource(R.string.order_discard_title),
        message = stringResource(R.string.order_discard_message),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
