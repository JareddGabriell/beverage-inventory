package app.beverageinventory.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.beverageinventory.R

/**
 * Conta: who is signed in, the theme and, for the manager only, the staff
 * management. A session of an older build has no [username] until its next
 * refresh, and shows the role alone.
 */
@Composable
fun AccountScreen(username: String, isManager: Boolean, onTheme: () -> Unit, onStaff: () -> Unit) {
    val role = stringResource(if (isManager) R.string.account_role_manager else R.string.account_role_staff)
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (username.isEmpty()) {
            ListItem { Text(role) }
        } else {
            ListItem(supportingContent = { Text(role) }) { Text(username) }
        }
        HorizontalDivider()
        AccountEntry(R.string.theme_title, R.drawable.ic_palette, onTheme)
        if (isManager) AccountEntry(R.string.staff_title, R.drawable.ic_group, onStaff)
    }
}

@Composable
private fun AccountEntry(@StringRes title: Int, @DrawableRes icon: Int, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
    ) { Text(stringResource(title)) }
}
