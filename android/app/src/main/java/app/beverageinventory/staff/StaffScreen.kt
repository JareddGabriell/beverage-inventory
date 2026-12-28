package app.beverageinventory.staff

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.data.staff.StaffError
import app.beverageinventory.data.staff.StaffMember
import app.beverageinventory.ui.list.ADD_BUTTON_SPACE
import app.beverageinventory.ui.list.AddButton
import app.beverageinventory.ui.theme.AppButton

/** What the manager does in the staff management. */
class StaffActions(
    val onRetry: () -> Unit = {},
    val onDeactivate: (StaffMember) -> Unit = {},
    val onConfirmDeactivation: () -> Unit = {},
    val onDismissDeactivation: () -> Unit = {},
    /** For a member, or null for someone new. */
    val onInvite: (StaffMember?) -> Unit = {},
    val onShareInvite: (InviteToShare) -> Unit = {},
    val onCloseInvite: () -> Unit = {},
)

/** The staff management, connected to its ViewModel. */
@Composable
fun StaffRoute(viewModel: StaffViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose {}
    }
    StaffScreen(
        state,
        StaffActions(
            onRetry = viewModel::onRetry,
            onDeactivate = viewModel::onDeactivate,
            onConfirmDeactivation = viewModel::onConfirmDeactivation,
            onDismissDeactivation = viewModel::onDismissDeactivation,
            onInvite = viewModel::onInvite,
            onShareInvite = { context.startActivity(shareInviteIntent(context, it)) },
            onCloseInvite = viewModel::onCloseInvite,
        ),
    )
}

/**
 * The staff by name, with who still has access. The menu of an active member
 * gives an invite for a new password or takes the access away; the button
 * invites someone new. Nothing shows without a connection but the reason and
 * a retry.
 */
@Composable
fun StaffScreen(state: StaffUiState, actions: StaffActions) {
    // Back, the arrow of the bar included, waits for the answer to an action:
    // leaving would hide that a deactivation failed, or the code of an invite.
    BackHandler(enabled = state.busy && state.members != null) {}
    if (state.members == null) {
        NoList(state, actions.onRetry)
    } else {
        StaffList(state.members, state, actions)
    }
    state.toDeactivate?.let {
        DeactivateDialog(it, onConfirm = actions.onConfirmDeactivation, onDismiss = actions.onDismissDeactivation)
    }
    state.invite?.let {
        InviteDialog(it, onShare = { actions.onShareInvite(it) }, onClose = actions.onCloseInvite)
    }
}

/** The list is on its way, or why it did not come. */
@Composable
private fun NoList(state: StaffUiState, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (state.busy) CircularProgressIndicator()
        state.error?.let {
            Text(
                text = stringResource(it.text),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            AppButton(onClick = onRetry) { Text(stringResource(R.string.staff_retry)) }
        }
    }
}

@Composable
private fun StaffList(members: List<StaffMember>, state: StaffUiState, actions: StaffActions) {
    Column(modifier = Modifier.fillMaxSize()) {
        // Above the list and not in it: the member of the action can be far down.
        state.error?.let {
            Text(
                text = stringResource(it.text),
                modifier = Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            if (members.isEmpty()) {
                Text(
                    text = stringResource(R.string.staff_empty),
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = ADD_BUTTON_SPACE)) {
                items(members, key = { it.id }) { member ->
                    MemberListItem(
                        member = member,
                        menuEnabled = !state.busy,
                        onInvite = { actions.onInvite(member) },
                        onDeactivate = { actions.onDeactivate(member) },
                    )
                    HorizontalDivider()
                }
            }
            if (state.busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
            AddButton(
                text = stringResource(R.string.staff_invite_new),
                onClick = { actions.onInvite(null) },
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
private fun MemberListItem(
    member: StaffMember,
    menuEnabled: Boolean,
    onInvite: () -> Unit,
    onDeactivate: () -> Unit,
) {
    val details = if (member.active) R.string.staff_member_active else R.string.staff_member_inactive
    // An inactive member stays in the list, and there is nothing left to do with it (#52: no reactivation).
    val menu: (@Composable () -> Unit)? =
        if (member.active) ({ MemberMenu(member, menuEnabled, onInvite, onDeactivate) }) else null
    ListItem(
        supportingContent = { Text(stringResource(details, member.username)) },
        trailingContent = menu,
    ) {
        Text(
            text = member.name,
            color = with(MaterialTheme.colorScheme) { if (member.active) onSurface else onSurfaceVariant },
        )
    }
}

@Composable
private fun MemberMenu(member: StaffMember, enabled: Boolean, onInvite: () -> Unit, onDeactivate: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun closeAnd(action: () -> Unit): () -> Unit = {
        expanded = false
        action()
    }
    Box {
        IconButton(onClick = { expanded = true }, enabled = enabled) {
            Icon(
                painter = painterResource(R.drawable.ic_more_vert),
                contentDescription = stringResource(R.string.staff_member_options, member.name),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            MemberMenuItems(onInvite = closeAnd(onInvite), onDeactivate = closeAnd(onDeactivate))
        }
    }
}

@Composable
internal fun MemberMenuItems(onInvite: () -> Unit, onDeactivate: () -> Unit) {
    DropdownMenuItem(text = { Text(stringResource(R.string.staff_invite_reset)) }, onClick = onInvite)
    DropdownMenuItem(
        text = { Text(stringResource(R.string.staff_deactivate), color = MaterialTheme.colorScheme.error) },
        onClick = onDeactivate,
    )
}

@get:StringRes
private val StaffError.text: Int
    get() = when (this) {
        StaffError.NoConnection -> R.string.staff_error_no_connection
        StaffError.MemberInactive -> R.string.staff_error_member_inactive
        StaffError.Failed -> R.string.account_error_failed
    }
