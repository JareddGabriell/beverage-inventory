package app.beverageinventory.product

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.ui.list.ADD_BUTTON_SPACE
import app.beverageinventory.ui.list.AddButton
import app.beverageinventory.ui.theme.AppTextButton
import java.util.UUID

/** What the manager does in the products of a supplier. Staff only reads them. */
class SupplierProductsActions(
    val onEditSupplier: () -> Unit = {},
    val onNew: () -> Unit = {},
    val onEdit: (UUID) -> Unit = {},
)

/** The products of the supplier [supplierId], connected to their ViewModel. */
@Composable
fun SupplierProductsRoute(
    supplierId: UUID,
    isManager: Boolean,
    actions: SupplierProductsActions,
    onGone: () -> Unit,
    viewModel: SupplierProductsViewModel =
        hiltViewModel<SupplierProductsViewModel, SupplierProductsViewModel.Factory> { it.create(supplierId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnGone by rememberUpdatedState(onGone)
    // LANDMINE: not a LaunchedEffect. The back gesture shows this screen while
    // the editor is still on top, when it cannot close, and the effect would
    // not run again once the editor is gone. Resumed means it is on top.
    LifecycleResumeEffect(state.gone) {
        if (state.gone) currentOnGone()
        onPauseOrDispose {}
    }
    SupplierProductsScreen(state, isManager, actions)
}

/** The supplier, then its products by name. The manager edits both and adds products; staff only reads. */
@Composable
fun SupplierProductsScreen(state: SupplierProductsUiState, isManager: Boolean, actions: SupplierProductsActions) {
    val supplier = state.supplier ?: return
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (isManager) ADD_BUTTON_SPACE else 0.dp),
        ) {
            item {
                SupplierHeader(supplier, onEdit = if (isManager) actions.onEditSupplier else null)
                HorizontalDivider()
            }
            if (state.products.isEmpty()) {
                item { NoProducts(isManager) }
            }
            items(state.products, key = { it.id.toString() }) { product ->
                ProductListItem(product, onClick = if (isManager) ({ actions.onEdit(product.id) }) else null)
                HorizontalDivider()
            }
        }
        if (isManager) {
            AddButton(
                text = stringResource(R.string.product_new),
                onClick = actions.onNew,
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
private fun SupplierHeader(supplier: SupplierItem, onEdit: (() -> Unit)?) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
        val textModifier = Modifier.padding(horizontal = 16.dp)
        Text(
            text = supplier.name,
            modifier = textModifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        listOfNotNull(supplier.whatsapp, supplier.notes).forEach {
            Text(
                text = it,
                modifier = textModifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onEdit != null) {
            // The padding inside a text button is 12dp: with 4dp its text lines up with the name.
            AppTextButton(onClick = onEdit, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) {
                Text(stringResource(R.string.supplier_edit))
            }
        }
    }
}

@Composable
private fun NoProducts(isManager: Boolean) {
    Text(
        text = stringResource(if (isManager) R.string.products_empty_manager else R.string.products_empty_staff),
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun ProductListItem(product: ProductItem, onClick: (() -> Unit)?) {
    val supporting: @Composable () -> Unit = {
        Column {
            product.description?.let { Text(it) }
            Text(pluralStringResource(R.plurals.product_package, product.unitsPerPackage, product.unitsPerPackage))
            product.stockLevels?.let { Text(stringResource(R.string.product_stock_levels, it.minimum, it.target)) }
        }
    }
    if (onClick == null) {
        ListItem(supportingContent = supporting) { Text(product.name) }
    } else {
        ListItem(onClick = onClick, supportingContent = supporting) { Text(product.name) }
    }
}
