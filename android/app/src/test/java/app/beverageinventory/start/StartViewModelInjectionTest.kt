package app.beverageinventory.start

import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation3.runtime.NavEntry
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.di.ClockModule
import app.beverageinventory.navigation.AppNavDisplay
import app.beverageinventory.navigation.StartKey
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The Hilt graph builds, and hiltViewModel() inside a Navigation 3 entry
 * hosted by the Hilt-injected MainActivity returns the sample ViewModel with
 * its constructor dependency injected (here a fixed clock that replaces
 * ClockModule). The test sets its own AppNavDisplay content: no production
 * entry uses StartViewModel yet (#61).
 */
@HiltAndroidTest
@UninstallModules(ClockModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class StartViewModelInjectionTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val clock: Clock = Clock.fixed(Instant.parse("2026-03-14T12:00:00Z"), ZoneOffset.UTC)

    @Test
    fun hiltViewModelInANavigationEntryGetsTheInjectedClock() {
        var viewModel: StartViewModel? = null
        compose.activity.setContent {
            AppNavDisplay(
                backStack = listOf(StartKey),
                onBack = {},
                entryProvider = { key -> NavEntry(key) { viewModel = hiltViewModel<StartViewModel>() } },
            )
        }

        compose.runOnIdle {
            assertThat(viewModel).isNotNull()
            assertThat(viewModel!!.uiState.value).isEqualTo(StartUiState(today = LocalDate.of(2026, 3, 14)))
        }
    }
}
