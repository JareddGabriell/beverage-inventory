package app.beverageinventory.ui.form

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.beverageinventory.R
import app.beverageinventory.ui.theme.AppTextButton

/** Asks before something of the catalog is deleted. [message] says what goes with it and what stays. */
@Composable
fun DeleteDialog(title: String, message: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { AppTextButton(onClick = onConfirm) { Text(stringResource(R.string.delete_confirm)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
