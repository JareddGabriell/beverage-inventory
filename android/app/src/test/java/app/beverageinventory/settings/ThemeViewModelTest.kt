package app.beverageinventory.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.data.settings.ThemeRepository
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** The theme setting as the app root and the screen see it, on a real DataStore file (#69). */
@RunWith(AndroidJUnit4::class)
class ThemeViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theFirstTimeTheThemeFollowsTheSystem() = runTest {
        ThemeViewModel(repository()).uiState.test {
            assertThat(awaitItem()).isEqualTo(ThemeUiState(mode = null))
            assertThat(awaitItem()).isEqualTo(ThemeUiState(ThemeMode.System))
        }
    }

    @Test
    fun aSelectionChangesTheThemeOfTheWholeApp() = runTest {
        val repository = repository()
        val screen = ThemeViewModel(repository)

        // The app root has a ViewModel of its own.
        ThemeViewModel(repository).uiState.test {
            assertThat(awaitItem()).isEqualTo(ThemeUiState(mode = null))
            assertThat(awaitItem()).isEqualTo(ThemeUiState(ThemeMode.System))
            screen.onSelect(ThemeMode.Dark)
            assertThat(awaitItem()).isEqualTo(ThemeUiState(ThemeMode.Dark))
            screen.onSelect(ThemeMode.Light)
            assertThat(awaitItem()).isEqualTo(ThemeUiState(ThemeMode.Light))
        }
    }

    private fun TestScope.repository() = ThemeRepository(
        PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { folder.root.resolve("settings.preferences_pb") },
        ),
    )
}
