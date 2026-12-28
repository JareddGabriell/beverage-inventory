package app.beverageinventory.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.data.settings.ThemeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** [mode] is null while the setting is being read. */
data class ThemeUiState(val mode: ThemeMode? = null)

/** The theme setting, for the app root that applies it and the screen that changes it (#69). */
@HiltViewModel
class ThemeViewModel @Inject constructor(private val themes: ThemeRepository) : ViewModel() {
    val uiState: StateFlow<ThemeUiState> = themes.mode
        .map { ThemeUiState(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), ThemeUiState())

    fun onSelect(mode: ThemeMode) {
        viewModelScope.launch { themes.setMode(mode) }
    }

    private companion object {
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
