package app.beverageinventory.shell

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beverageinventory.R
import app.beverageinventory.ui.theme.AppTextButton

/** The state of the sync. A tap opens the queue of this device. */
@Composable
fun SyncIndicator(state: SyncIndicatorUiState, onClick: () -> Unit) {
    when (state) {
        SyncIndicatorUiState.Loading -> Unit
        SyncIndicatorUiState.Synced ->
            Indicator(R.drawable.ic_sync_synced, stringResource(R.string.sync_synced), onClick)
        is SyncIndicatorUiState.Sending -> Indicator(
            R.drawable.ic_sync_sending,
            pluralStringResource(R.plurals.sync_sending, state.items, state.items),
            onClick,
        )
        is SyncIndicatorUiState.Offline -> Indicator(
            R.drawable.ic_sync_offline,
            pluralStringResource(R.plurals.sync_offline, state.queued, state.queued),
            onClick,
        )
        SyncIndicatorUiState.NotReceiving ->
            Indicator(R.drawable.ic_sync_stuck, stringResource(R.string.sync_not_receiving), onClick)
        is SyncIndicatorUiState.WaitingForManager -> Indicator(
            R.drawable.ic_sync_waiting,
            pluralStringResource(R.plurals.sync_waiting, state.items, state.items),
            onClick,
        )
    }
}

@Composable
private fun Indicator(@DrawableRes icon: Int, text: String, onClick: () -> Unit) {
    val opens = stringResource(R.string.sync_open_queue)
    // Without an action, the label joins the click of the button.
    AppTextButton(onClick = onClick, modifier = Modifier.semantics { onClick(label = opens, action = null) }) {
        Icon(painterResource(icon), contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
