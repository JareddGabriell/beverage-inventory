package app.beverageinventory.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import kotlinx.serialization.Serializable
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The tabs, and the screens opened over them, on the real NavDisplay with entries of the test. */
@RunWith(AndroidJUnit4::class)
class TabNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var navigation: TabNavigation
    private val viewModels = mutableMapOf<NavKey, ProbeViewModel>()
    private val openings = mutableMapOf<NavKey, Int>()

    @Test
    fun startsOnTheFirstTab() {
        show()

        compose.onNodeWithText("$FirstTab").assertIsDisplayed()
    }

    @Test
    fun selectingATabShowsIt() {
        show()

        act { select(SecondTab) }

        compose.onNodeWithText("$SecondTab").assertIsDisplayed()
        compose.onNodeWithText("$FirstTab").assertDoesNotExist()
    }

    @Test
    fun backFromAnotherTabReturnsToTheFirst() {
        show()
        act { select(SecondTab) }

        act { back() }

        compose.onNodeWithText("$FirstTab").assertIsDisplayed()
    }

    @Test
    fun anOpenedScreenCoversItsTabAndBackReturnsToTheTab() {
        show()
        act { select(SecondTab) }

        act { open(Detail) }
        compose.onNodeWithText("$Detail").assertIsDisplayed()
        act { back() }

        compose.onNodeWithText("$SecondTab").assertIsDisplayed()
    }

    /** A leaving screen can still be tapped during its exit animation. */
    @Test
    fun aDoubleTapOpensOneScreen() {
        show()

        act {
            open(Detail)
            open(Detail)
        }
        act { back() }

        compose.runOnIdle { assertThat(navigation.current).isEqualTo(FirstTab) }
    }

    /** Its work can end while the screen still moves in, when taps do not count yet. */
    @Test
    fun aFinishedScreenClosesEvenBeforeItHasSettled() {
        show()

        act {
            open(Detail)
            finish(Detail)
        }

        compose.runOnIdle { assertThat(navigation.current).isEqualTo(FirstTab) }
    }

    /** The user went back meanwhile: what shows now is not the screen that finished. */
    @Test
    fun aScreenThatIsNotOnTopClosesNothingWhenItFinishes() {
        show()
        act { open(Detail) }

        act { finish(SecondTab) }

        compose.runOnIdle { assertThat(navigation.current).isEqualTo(Detail) }
    }

    /** What is typed in a tab, such as a count, is still there after a look at another one. */
    @Test
    fun eachTabKeepsItsViewModelAndItsStateWhileAnotherShows() {
        show()
        act { select(SecondTab) }
        val before = compose.runOnIdle { viewModels.toMap() }

        act { select(FirstTab) }
        compose.runOnIdle { assertThat(before.values.map { it.cleared }).containsExactly(false, false) }
        act { select(SecondTab) }

        compose.runOnIdle {
            for (tab in listOf(FirstTab, SecondTab)) {
                assertThat(viewModels.getValue(tab) === before.getValue(tab)).isTrue()
                assertThat(openings.getValue(tab)).isEqualTo(1)
            }
        }
    }

    @Test
    fun aClosedScreenLosesItsViewModel() {
        show()
        act { open(Detail) }
        val detail = compose.runOnIdle { viewModels.getValue(Detail) }

        act { back() }

        compose.runOnIdle { assertThat(detail.cleared).isTrue() }
    }

    /** On a shared phone, the next user must not find what the previous one typed. */
    @Test
    fun leavingTheTabsClearsTheirViewModels() {
        var signedIn by mutableStateOf(true)
        compose.setContent { if (signedIn) Content() }
        act { select(SecondTab) }
        val both = compose.runOnIdle { listOf(viewModels.getValue(FirstTab), viewModels.getValue(SecondTab)) }

        compose.runOnIdle { signedIn = false }

        compose.runOnIdle { assertThat(both.map { it.cleared }).containsExactly(true, true) }
    }

    @Test
    fun theTabAndTheOpenedScreenAreRestoredAfterProcessDeath() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Content() }
        act { select(SecondTab) }
        act { open(Detail) }

        restoration.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("$Detail").assertIsDisplayed()
        act { back() }
        compose.onNodeWithText("$SecondTab").assertIsDisplayed()
    }

    private fun show() = compose.setContent { Content() }

    @Composable
    private fun Content() {
        navigation = rememberTabNavigation(listOf(FirstTab, SecondTab))
        AppNavDisplay(
            entries = navigation.entries { key ->
                NavEntry(key) {
                    viewModels[key] = viewModel { ProbeViewModel() }
                    // Counts how often the entry starts without its saved state.
                    rememberSaveable { mutableIntStateOf(openings.merge(key, 1, Int::plus)!!) }
                    Text("$key")
                }
            },
            onBack = navigation::back,
        )
    }

    private fun act(change: TabNavigation.() -> Unit) = compose.runOnIdle { navigation.change() }

    @Serializable
    data object FirstTab : NavKey

    @Serializable
    data object SecondTab : NavKey

    @Serializable
    data object Detail : NavKey

    class ProbeViewModel : ViewModel() {
        var cleared = false
            private set

        override fun onCleared() {
            cleared = true
        }
    }
}
