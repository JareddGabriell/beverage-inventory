package app.beverageinventory.product

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.domain.ProductProblem
import app.beverageinventory.ui.form.DeleteDialog
import app.beverageinventory.ui.form.FormColumn
import app.beverageinventory.ui.form.FormError
import app.beverageinventory.ui.theme.AppButton
import app.beverageinventory.ui.theme.AppTextButton
import java.util.UUID

/** What the user does in the product editor. */
class ProductEditorActions(
    val onNameChange: (String) -> Unit = {},
    val onDescriptionChange: (String) -> Unit = {},
    val onUnitsPerPackageChange: (String) -> Unit = {},
    val onMinimumChange: (String) -> Unit = {},
    val onTargetChange: (String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onDismissDelete: () -> Unit = {},
)

/** The editor of the product [productId] of a supplier, or of a new one when it is null, connected to its ViewModel. */
@Composable
fun ProductEditorRoute(
    supplierId: UUID,
    productId: UUID?,
    onFinished: () -> Unit,
    viewModel: ProductEditorViewModel =
        hiltViewModel<ProductEditorViewModel, ProductEditorViewModel.Factory> { it.create(supplierId, productId) },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnFinished by rememberUpdatedState(onFinished)
    LaunchedEffect(state.finished) { if (state.finished) currentOnFinished() }
    ProductEditorScreen(
        state = state,
        actions = ProductEditorActions(
            onNameChange = viewModel::onNameChange,
            onDescriptionChange = viewModel::onDescriptionChange,
            onUnitsPerPackageChange = viewModel::onUnitsPerPackageChange,
            onMinimumChange = viewModel::onMinimumChange,
            onTargetChange = viewModel::onTargetChange,
            onSave = viewModel::onSave,
            onDelete = viewModel::onDelete,
            onConfirmDelete = viewModel::onConfirmDelete,
            onDismissDelete = viewModel::onDismissDelete,
        ),
    )
}

/** The fields of a product, with the delete below for one that exists. */
@Composable
fun ProductEditorScreen(state: ProductEditorUiState, actions: ProductEditorActions) {
    FormColumn(verticalArrangement = Arrangement.Top) { fieldModifier ->
        OutlinedTextField(
            value = state.name,
            onValueChange = actions.onNameChange,
            modifier = fieldModifier,
            enabled = !state.loading,
            label = { Text(stringResource(R.string.product_name)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Next,
            ),
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = state.description,
            onValueChange = actions.onDescriptionChange,
            modifier = fieldModifier,
            enabled = !state.loading,
            label = { Text(stringResource(R.string.product_description)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        )
        Spacer(Modifier.height(16.dp))
        NumberField(
            value = state.unitsPerPackage,
            onValueChange = actions.onUnitsPerPackageChange,
            label = R.string.product_package_label,
            hint = R.string.product_package_help,
            problem = unitsPerPackageProblem(state.problems),
            enabled = !state.loading,
            modifier = fieldModifier,
        )
        Spacer(Modifier.height(16.dp))
        NumberField(
            value = state.minimum,
            onValueChange = actions.onMinimumChange,
            label = R.string.product_minimum,
            hint = R.string.product_minimum_hint,
            problem = minimumProblem(state.problems),
            enabled = !state.loading,
            modifier = fieldModifier,
        )
        Spacer(Modifier.height(16.dp))
        NumberField(
            value = state.target,
            onValueChange = actions.onTargetChange,
            label = R.string.product_target,
            hint = R.string.product_target_hint,
            problem = targetProblem(state.problems),
            enabled = !state.loading,
            modifier = fieldModifier,
            imeAction = ImeAction.Done,
        )
        FormError(deletedMessage(state)?.let { stringResource(it) }, fieldModifier)
        Spacer(Modifier.height(24.dp))
        AppButton(onClick = actions.onSave, modifier = fieldModifier, enabled = state.canSave) {
            Text(stringResource(R.string.product_save))
        }
        if (state.exists) {
            Spacer(Modifier.height(16.dp))
            AppTextButton(onClick = actions.onDelete, modifier = fieldModifier) {
                Text(stringResource(R.string.product_delete), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (state.confirmingDelete) {
        ProductDeleteDialog(onConfirm = actions.onConfirmDelete, onDismiss = actions.onDismissDelete)
    }
}

/** Asks before a product is deleted. */
@Composable
internal fun ProductDeleteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DeleteDialog(
        title = stringResource(R.string.product_delete_title),
        message = stringResource(R.string.product_delete_message),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

/** A whole number, with the [hint] below it or, in its place, the [problem] of the last attempt to save. */
@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    @StringRes hint: Int,
    @StringRes problem: Int?,
    enabled: Boolean,
    modifier: Modifier,
    imeAction: ImeAction = ImeAction.Next,
) {
    // The refusal comes from the button below, so a screen reader has to be told.
    val announced = if (problem != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        label = { Text(stringResource(label)) },
        supportingText = { Text(stringResource(problem ?: hint), modifier = announced) },
        isError = problem != null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = imeAction),
    )
}

@StringRes
private fun unitsPerPackageProblem(problems: Set<ProductProblem>): Int? =
    if (ProductProblem.UnitsPerPackageInvalid in problems) R.string.product_package_refused else null

@StringRes
private fun minimumProblem(problems: Set<ProductProblem>): Int? = when {
    ProductProblem.MinimumInvalid in problems -> R.string.product_stock_refused
    ProductProblem.MinimumMissing in problems -> R.string.product_minimum_missing
    ProductProblem.MinimumAboveTarget in problems -> R.string.product_minimum_above_target
    else -> null
}

@StringRes
private fun targetProblem(problems: Set<ProductProblem>): Int? = when {
    ProductProblem.TargetInvalid in problems -> R.string.product_stock_refused
    ProductProblem.TargetMissing in problems -> R.string.product_target_missing
    else -> null
}

@StringRes
private fun deletedMessage(state: ProductEditorUiState): Int? = when {
    state.supplierDeleted -> R.string.product_supplier_deleted_elsewhere
    state.productDeleted -> R.string.product_deleted_elsewhere
    else -> null
}
