package app.beverageinventory.supplier

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.ui.form.FormColumn
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppTextButton
import java.util.UUID

/** What the user does in the supplier editor. */
class SupplierEditorActions(
    val onNameChange: (String) -> Unit = {},
    val onWhatsappChange: (String) -> Unit = {},
    val onNotesChange: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onDismissDelete: () -> Unit = {},
)

/** The editor of the supplier [supplierId], or of a new one when it is null, connected to its ViewModel. */
@Composable
fun SupplierEditorRoute(
    supplierId: UUID?,
    onFinished: () -> Unit,
    viewModel: SupplierEditorViewModel =
        hiltViewModel<SupplierEditorViewModel, SupplierEditorViewModel.Factory> { it.create(supplierId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(state.finished) { if (state.finished) currentOnFinished() }
    SupplierEditorScreen(
        state = state,
        actions = SupplierEditorActions(
            onNameChange = viewModel::onNameChange,
            onWhatsappChange = viewModel::onWhatsappChange,
            onNotesChange = viewModel::onNotesChange,
            onSave = viewModel::onSave,
            onDelete = viewModel::onDelete,
            onConfirmDelete = viewModel::onConfirmDelete,
            onDismissDelete = viewModel::onDismissDelete,
        ),
    )
}

/** The fields of a supplier, with the delete below for one that exists. */
@Composable
fun SupplierEditorScreen(state: SupplierEditorUiState, actions: SupplierEditorActions) {
    FormColumn(verticalArrangement = Arrangement.Top) { fieldModifier ->
        OutlinedTextField(
            value = state.name,
            onValueChange = actions.onNameChange,
            modifier = fieldModifier,
            enabled = !state.loading,
            label = { Text(stringResource(R.string.supplier_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Words,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(16.dp))
        WhatsappField(state, actions.onWhatsappChange, fieldModifier)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = state.notes,
            onValueChange = actions.onNotesChange,
            modifier = fieldModifier,
            enabled = !state.loading,
            label = { Text(stringResource(R.string.supplier_notes)) },
            minLines = 3,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        FormError(
            text = if (state.deletedElsewhere) stringResource(R.string.supplier_deleted_elsewhere) else null,
            modifier = fieldModifier,
        )
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = actions.onSave, modifier = fieldModifier, enabled = state.canSave) {
            Text(stringResource(R.string.supplier_save))
        }
        if (state.exists) {
            Spacer(Modifier.height(16.dp))
            AppTextButton(onClick = actions.onDelete, modifier = fieldModifier) {
                Text(stringResource(R.string.supplier_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (state.confirmingDelete) {
        SupplierDeleteDialog(onConfirm = actions.onConfirmDelete, onDismiss = actions.onDismissDelete)
    }
}

@Composable
private fun WhatsappField(state: SupplierEditorUiState, onChange: (String) -> Unit, modifier: Modifier) {
    val hint = if (state.whatsappRefused) R.string.supplier_whatsapp_refused else R.string.supplier_whatsapp_hint
    // The refusal comes from the button below, so a screen reader has to be told.
    val announced =
        if (state.whatsappRefused) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    OutlinedTextField(
        value = state.whatsapp,
        onValueChange = onChange,
        modifier = modifier,
        enabled = !state.loading,
        label = { Text(stringResource(R.string.supplier_whatsapp)) },
        supportingText = { Text(stringResource(hint), modifier = announced) },
        isError = state.whatsappRefused,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
    )
}

/** Asks before a supplier and its products are deleted. */
@Composable
internal fun SupplierDeleteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.supplier_delete_title)) },
        text = { Text(stringResource(R.string.supplier_delete_message)) },
        confirmButton = {
            AppTextButton(onClick = onConfirm) { Text(stringResource(R.string.supplier_delete_confirm)) }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
