package app.beverageinventory.order

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppOutlinedButton
import app.beverageinventory.ui.theme.AppTextButton
import java.util.UUID

/** What the manager does in the review of an order. */
class SupplierOrderActions(
    val onAddPackage: (UUID) -> Unit = {},
    val onRemovePackage: (UUID) -> Unit = {},
    val onMessageChange: (String) -> Unit = {},
    val onRebuildMessage: () -> Unit = {},
    val onSend: () -> Unit = {},
    val onCopy: () -> Unit = {},
)

/** The order of the supplier [supplierId], connected to its ViewModel. */
@Composable
fun SupplierOrderRoute(
    supplierId: UUID,
    viewModel: SupplierOrderViewModel =
        hiltViewModel<SupplierOrderViewModel, SupplierOrderViewModel.Factory> { it.create(supplierId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel, context) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is OrderEffect.OpenWhatsApp -> if (!context.openWhatsApp(effect.link)) viewModel.onCannotOpen()
                is OrderEffect.Copy -> context.copyMessage(effect.text)
            }
        }
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose {}
    }
    SupplierOrderScreen(
        state = state,
        actions = SupplierOrderActions(
            onAddPackage = viewModel::onAddPackage,
            onRemovePackage = viewModel::onRemovePackage,
            onMessageChange = viewModel::onMessageChange,
            onRebuildMessage = viewModel::onRebuildMessage,
            onSend = viewModel::onSend,
            onCopy = viewModel::onCopy,
        ),
    )
}

/** The products to order with their packages, then the message and the buttons that send and copy it. */
@Composable
fun SupplierOrderScreen(state: SupplierOrderUiState, actions: SupplierOrderActions) {
    if (state.gone) {
        Text(
            text = stringResource(R.string.order_gone),
            modifier = Modifier.fillMaxWidth().padding(24.dp),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        return
    }
    val supplierName = state.supplierName ?: return
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            // The keyboard shrinks the list, which then scrolls the message
            // above it (edge-to-edge skill, IME section).
            .fitInside(WindowInsetsRulers.Ime.current),
    ) {
        item(key = "supplier") {
            SupplierHeader(supplierName, state.whatsapp)
            HorizontalDivider()
        }
        items(state.lines, key = { it.productId.toString() }) { line ->
            ProductOrder(line, actions)
            HorizontalDivider()
        }
        item(key = "message") { Message(state, actions) }
    }
}

@Composable
private fun SupplierHeader(name: String, whatsapp: String?) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(text = name, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        Text(
            text = whatsapp ?: stringResource(R.string.order_no_number),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ProductOrder(line: OrderLine, actions: SupplierOrderActions) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Text(text = line.name, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.order_stock, line.countedUnits, line.target),
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageButton(
                icon = R.drawable.ic_remove,
                description = stringResource(R.string.order_remove_package, line.name),
                enabled = line.packages > 0,
                onClick = { actions.onRemovePackage(line.productId) },
            )
            Quantity(line, Modifier.weight(1f))
            PackageButton(
                icon = R.drawable.ic_add,
                description = stringResource(R.string.order_add_package, line.name),
                enabled = true,
                onClick = { actions.onAddPackage(line.productId) },
            )
        }
    }
}

/** The packages and, on a line of their own, the units: together they would break in the middle of a number and its "un". */
@Composable
private fun Quantity(line: OrderLine, modifier: Modifier) {
    Column(
        // The buttons change it, so a screen reader has to be told.
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val leftOut = line.packages == 0
        Text(
            text = if (leftOut) {
                stringResource(R.string.order_left_out)
            } else {
                pluralStringResource(R.plurals.order_quantity, line.packages, line.packages, line.unitsPerPackage)
            },
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        if (!leftOut) {
            Text(
                text = stringResource(R.string.order_units, line.units),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PackageButton(@DrawableRes icon: Int, description: String, enabled: Boolean, onClick: () -> Unit) {
    AppOutlinedButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = description)
    }
}

@Composable
private fun Message(state: SupplierOrderUiState, actions: SupplierOrderActions) {
    // LANDMINE: not the String overload, which leaves the cursor where it was
    // when a quantity or a button builds the message again. What is typed next
    // would land in the middle of it.
    var typed by remember { mutableStateOf(TextFieldValue()) }
    val shown = if (typed.text == state.message) typed else TextFieldValue(state.message, TextRange(state.message.length))
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp)) {
        OutlinedTextField(
            value = shown,
            onValueChange = {
                typed = it
                if (it.text != state.message) actions.onMessageChange(it.text)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.order_message)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        if (state.outdated) {
            FormError(stringResource(R.string.order_outdated))
            AppTextButton(
                onClick = actions.onRebuildMessage,
                // The padding inside a text button is 12dp: its text lines up with the notice.
                modifier = Modifier.offset(x = (-12).dp),
            ) {
                Text(stringResource(R.string.order_rebuild))
            }
        }
        if (state.cannotOpen) FormError(stringResource(R.string.order_cannot_open))
        AppButton(
            onClick = actions.onSend,
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            enabled = state.canSend,
        ) {
            Text(stringResource(R.string.order_send))
        }
        AppOutlinedButton(
            onClick = actions.onCopy,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            enabled = state.canSend,
        ) {
            Text(stringResource(R.string.order_copy))
        }
    }
}
