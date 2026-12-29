package app.beverageinventory.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.beverageinventory.R

/** The avatar of the signed-in user, which opens the panel with Conta and Sair. */
@Composable
fun AccountPanel(username: String, onAccount: () -> Unit, onSignOut: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun closeAnd(action: () -> Unit): () -> Unit = {
        expanded = false
        action()
    }
    Box {
        IconButton(onClick = { expanded = true }) { Avatar(username) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            AccountPanelItems(onAccount = closeAnd(onAccount), onSignOut = closeAnd(onSignOut))
        }
    }
}

@Composable
internal fun AccountPanelItems(onAccount: () -> Unit, onSignOut: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(R.string.account_title)) },
        onClick = onAccount,
        leadingIcon = { Icon(painterResource(R.drawable.ic_person), contentDescription = null) },
    )
    DropdownMenuItem(
        text = { Text(stringResource(R.string.sign_out)) },
        onClick = onSignOut,
        leadingIcon = { Icon(painterResource(R.drawable.ic_logout), contentDescription = null) },
    )
}

/**
 * The first letter of the [username], or a person for a session of an older
 * build, which has none until its next refresh. A screen reader hears what
 * the button opens instead.
 */
@Composable
private fun Avatar(username: String) {
    val description = stringResource(R.string.account_panel)
    Surface(
        modifier = Modifier.size(32.dp).clearAndSetSemantics { contentDescription = description },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (username.isEmpty()) {
                Icon(painterResource(R.drawable.ic_person), contentDescription = null, modifier = Modifier.size(20.dp))
            } else {
                Text(username.take(1).uppercase(), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
