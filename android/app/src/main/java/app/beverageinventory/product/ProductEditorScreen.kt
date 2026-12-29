package app.beverageinventory.product

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import app.beverageinventory.domain.PackageType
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
    val onPackageTypeChange: (PackageType) -> Unit = {},
    val onUnitsPerPackageChange: (String) -> Unit = {},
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
            onPackageTypeChange = viewModel::onPackageTypeChange,
            onUnitsPerPackageChange = viewModel::onUnitsPerPackageChange,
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
        PackageTypeField(
            selected = state.packageType,
            onSelect = actions.onPackageTypeChange,
            missing = ProductProblem.PackageTypeMissing in state.problems,
            enabled = !state.loading,
            modifier = fieldModifier,
        )
        Spacer(Modifier.height(16.dp))
        UnitsPerPackageField(state, onValueChange = actions.onUnitsPerPackageChange, modifier = fieldModifier)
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

/** The type of the package, picked from a list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PackageTypeField(
    selected: PackageType?,
    onSelect: (PackageType) -> Unit,
    missing: Boolean,
    enabled: Boolean,
    modifier: Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected?.let { stringResource(it.label) }.orEmpty(),
            onValueChange = {},
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
            enabled = enabled,
            readOnly = true,
            label = { Text(stringResource(R.string.product_package_type)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            supportingText = {
                HintOrProblem(
                    hint = R.string.product_package_type_hint,
                    problem = if (missing) R.string.product_package_type_missing else null,
                )
            },
            isError = missing,
            singleLine = true,
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            PackageTypeItems(
                onSelect = {
                    expanded = false
                    onSelect(it)
                },
            )
        }
    }
}

@Composable
internal fun PackageTypeItems(onSelect: (PackageType) -> Unit) {
    for (type in PackageType.entries) {
        DropdownMenuItem(text = { Text(stringResource(type.label)) }, onClick = { onSelect(type) })
    }
}

/** The units one package holds. A product sold by the unit holds 1, and the field is locked. */
@Composable
private fun UnitsPerPackageField(state: ProductEditorUiState, onValueChange: (String) -> Unit, modifier: Modifier) {
    val refused = ProductProblem.UnitsPerPackageInvalid in state.problems
    OutlinedTextField(
        value = state.unitsPerPackage,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = !state.loading && !state.unitsLocked,
        label = { Text(stringResource(R.string.product_units_per_package)) },
        supportingText = {
            HintOrProblem(
                hint = if (state.unitsLocked) {
                    R.string.product_units_per_package_locked
                } else {
                    R.string.product_units_per_package_hint
                },
                problem = if (refused) R.string.product_units_per_package_refused else null,
            )
        },
        isError = refused,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
    )
}

/** What a field asks for or, in its place, the [problem] of the last attempt to save. */
@Composable
private fun HintOrProblem(@StringRes hint: Int, @StringRes problem: Int?) {
    // The refusal comes from the button below, so a screen reader has to be told.
    val announced = if (problem != null) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
    Text(stringResource(problem ?: hint), modifier = announced)
}

@StringRes
private fun deletedMessage(state: ProductEditorUiState): Int? = when {
    state.supplierDeleted -> R.string.product_supplier_deleted_elsewhere
    state.productDeleted -> R.string.product_deleted_elsewhere
    else -> null
}
