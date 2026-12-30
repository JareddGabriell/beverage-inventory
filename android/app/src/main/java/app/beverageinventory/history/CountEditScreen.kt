package app.beverageinventory.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.ui.form.FormColumn
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import java.util.UUID

/** The edit of the product [productId] in the report [countId], connected to its ViewModel. */
@Composable
fun CountEditRoute(
    countId: UUID,
    productId: UUID,
    onFinished: () -> Unit,
    viewModel: CountEditViewModel =
        hiltViewModel<CountEditViewModel, CountEditViewModel.Factory> { it.create(countId, productId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(state.finished) { if (state.finished) currentOnFinished() }
    CountEditScreen(state, onUnitsChange = viewModel::onUnitsChange, onSave = viewModel::onSave)
}

/** The product of the edit with its units of now, the field of the new ones and the save. */
@Composable
fun CountEditScreen(state: CountEditUiState, onUnitsChange: (String) -> Unit, onSave: () -> Unit) {
    if (!state.loaded) return
    FormColumn(verticalArrangement = Arrangement.Top) { fieldModifier ->
        Text(
            text = state.product ?: stringResource(R.string.history_unknown_product),
            modifier = fieldModifier.semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = state.current?.let { stringResource(R.string.history_edit_current, it) }
                ?: stringResource(R.string.history_edit_left_out),
            modifier = fieldModifier,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        // The refusal comes from the button, so a screen reader has to be told.
        val refusal: (@Composable () -> Unit)? = if (state.refused) {
            { Text(stringResource(R.string.count_units_refused), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        } else {
            null
        }
        OutlinedTextField(
            value = state.units,
            onValueChange = onUnitsChange,
            modifier = fieldModifier,
            label = { Text(stringResource(R.string.history_edit_units)) },
            supportingText = refusal,
            isError = state.refused,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onSave() }),
        )
        FormError(
            text = when {
                state.reportRefused -> stringResource(R.string.history_edit_report_refused)
                state.productDeleted -> stringResource(R.string.product_deleted_elsewhere)
                else -> null
            },
            modifier = fieldModifier,
        )
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = onSave, modifier = fieldModifier, enabled = state.canSave) {
            Text(stringResource(R.string.history_edit_save))
        }
    }
}
