package app.beverageinventory.session

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.beverageinventory.R
import app.beverageinventory.ui.theme.AppTextButton

/** Warns that [pending] items of this device were not sent yet. They stay on it after the sign-out. */
@Composable
fun SignOutDialog(pending: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sign_out_pending_title)) },
        text = { Text(pluralStringResource(R.plurals.sign_out_pending_message, pending, pending)) },
        confirmButton = { AppTextButton(onClick = onConfirm) { Text(stringResource(R.string.sign_out)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
