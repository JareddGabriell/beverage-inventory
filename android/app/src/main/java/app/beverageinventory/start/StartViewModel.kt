package app.beverageinventory.start

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class StartUiState(val today: LocalDate)

/**
 * Sample ViewModel that proves the Hilt wiring (#42): constructor injection
 * and hiltViewModel() inside a Navigation 3 entry. The start screen does not
 * use it yet; the first feature screen replaces it (#61).
 */
@HiltViewModel
class StartViewModel @Inject constructor(clock: Clock) : ViewModel() {
    private val state = MutableStateFlow(StartUiState(today = LocalDate.now(clock)))
    val uiState: StateFlow<StartUiState> = state.asStateFlow()
}
