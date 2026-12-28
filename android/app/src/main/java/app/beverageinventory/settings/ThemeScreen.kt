package app.beverageinventory.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.beverageinventory.R
import app.beverageinventory.data.settings.ThemeMode

/** The theme setting, connected to its ViewModel. */
@Composable
fun ThemeRoute(viewModel: ThemeViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ThemeScreen(state, onSelect = viewModel::onSelect)
}

/** The three theme modes, with the one in use selected (#69). A tap applies the mode at once. */
@Composable
fun ThemeScreen(state: ThemeUiState, onSelect: (ThemeMode) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).selectableGroup()) {
        ThemeMode.entries.forEach { mode ->
            val selected = mode == state.mode
            ListItem(
                modifier = Modifier.selectable(selected, role = Role.RadioButton, onClick = { onSelect(mode) }),
                // The whole line is the option, so the button itself takes no tap.
                leadingContent = { RadioButton(selected = selected, onClick = null) },
            ) { Text(stringResource(mode.label)) }
        }
    }
}

@get:StringRes
private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.System -> R.string.theme_system
        ThemeMode.Light -> R.string.theme_light
        ThemeMode.Dark -> R.string.theme_dark
    }
