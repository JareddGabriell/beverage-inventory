package app.beverageinventory.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isFalse
import assertk.assertions.isNotSameInstanceAs
import assertk.assertions.isTrue
import kotlinx.serialization.Serializable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Navigation 3 setup: the start of each back stack and the per-entry ViewModel scope. */
@RunWith(AndroidJUnit4::class)
class AppNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun signedOutTheBackStackStartsOnTheLogin() {
        lateinit var backStack: NavBackStack<NavKey>
        compose.setContent { backStack = rememberSignedOutBackStack() }

        compose.runOnIdle { assertThat(backStack.toList()).containsExactly(LoginKey) }
    }

    @Test
    fun signedInTheBackStackStartsOnTheStartScreen() {
        lateinit var backStack: NavBackStack<NavKey>
        compose.setContent { backStack = rememberSignedInBackStack() }

        compose.runOnIdle { assertThat(backStack.toList()).containsExactly(StartKey) }
    }

    @Test
    fun eachEntryGetsItsOwnViewModelClearedWhenTheEntryIsPopped() {
        val backStack = mutableStateListOf<NavKey>(StartKey)
        val viewModels = mutableMapOf<NavKey, ProbeViewModel>()
        compose.setContent {
            AppNavDisplay(
                backStack = backStack,
                onBack = { backStack.removeLastOrNull() },
                entryProvider = { key -> NavEntry(key) { viewModels[key] = viewModel { ProbeViewModel() } } },
            )
        }

        compose.runOnIdle { backStack.add(OtherKey) }
        compose.runOnIdle { backStack.removeAt(backStack.lastIndex) }

        compose.runOnIdle {
            val start = viewModels.getValue(StartKey)
            val other = viewModels.getValue(OtherKey)
            assertThat(other).isNotSameInstanceAs(start)
            assertThat(other.cleared).isTrue()
            assertThat(start.cleared).isFalse()
        }
    }

    @Serializable
    private data object OtherKey : NavKey

    class ProbeViewModel : ViewModel() {
        var cleared = false
            private set

        override fun onCleared() {
            cleared = true
        }
    }
}
