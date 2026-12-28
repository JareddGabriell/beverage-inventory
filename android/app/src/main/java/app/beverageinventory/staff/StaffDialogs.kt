package app.beverageinventory.staff

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.beverageinventory.R
import app.beverageinventory.data.staff.StaffMember
import app.beverageinventory.ui.theme.AppTextButton

/** Asks before the [member] loses the access, which the app cannot give back. */
@Composable
fun DeactivateDialog(member: StaffMember, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.staff_deactivate_title, member.name)) },
        text = { Text(stringResource(R.string.staff_deactivate_message)) },
        confirmButton = {
            AppTextButton(onClick = onConfirm) { Text(stringResource(R.string.staff_deactivate_confirm)) }
        },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * The code of the [invite], which the server gives only this once. Only its
 * button closes it, not back or a tap outside, so the code is not lost by
 * accident. It stays after a share, which the manager can give up in the
 * share sheet.
 */
@Composable
fun InviteDialog(invite: InviteToShare, onShare: () -> Unit, onClose: () -> Unit) {
    val title = if (invite.member == null) R.string.staff_invite_new_title else R.string.staff_invite_reset
    AlertDialog(
        onDismissRequest = onClose,
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(stringResource(title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                invite.member?.let { Text(stringResource(R.string.staff_invite_for, it.name, it.username)) }
                Text(
                    text = invite.code,
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Text(stringResource(R.string.staff_invite_expiry, invite.expiresAt))
            }
        },
        confirmButton = { AppTextButton(onClick = onShare) { Text(stringResource(R.string.staff_invite_share)) } },
        dismissButton = { AppTextButton(onClick = onClose) { Text(stringResource(R.string.staff_invite_close)) } },
    )
}
