package app.beverageinventory

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.session.AppUiState
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isFalse
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The app root for each session state, in the Hilt-injected MainActivity (the
 * login entry gets its ViewModel from hiltViewModel()). The test sets the
 * state itself; SessionViewModelTest covers where it comes from.
 */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class BeverageInventoryAppTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun signedOutShowsTheLogin() {
        show(AppUiState.SignedOut)

        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signedInShowsTheTabs() {
        show(signedIn)

        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
        compose.onNodeWithText("Entrar").assertDoesNotExist()
    }

    @Test
    fun signedInShowsTheStateOfTheSync() {
        show(signedIn)

        // Room answers on its own thread.
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("Sincronizado").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun systemBackClosesTheScreenThenReturnsToTheFirstTabThenLeavesTheApp() {
        show(signedIn)
        compose.onNodeWithText("Histórico").performClick()
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Conta").performClick()
        compose.onNodeWithText("Tema").assertIsDisplayed()

        systemBack()
        compose.onNodeWithText("Histórico").assertIsSelected()
        systemBack()
        compose.onNodeWithText("Fornecedores").assertIsSelected()

        // Nothing in the app takes the next one, so the system closes the activity.
        compose.runOnIdle { assertThat(compose.activity.onBackPressedDispatcher.hasEnabledCallbacks()).isFalse() }
    }

    private fun systemBack() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    fun whileTheSessionIsReadNeitherShows() {
        show(AppUiState.Loading)

        compose.onNodeWithText("Entrar").assertDoesNotExist()
        compose.onNodeWithText("Fornecedores").assertDoesNotExist()
    }

    @Test
    fun createManagerAccountOpensItsScreenAndBackReturns() {
        show(AppUiState.SignedOut)

        compose.onNodeWithText("Criar conta de gerente").performScrollTo().performClick()
        compose.onNodeWithText("Código de instalação").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Voltar").performScrollTo().performClick()

        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun haveInviteOpensItsScreenAndSystemBackReturns() {
        show(AppUiState.SignedOut)

        compose.onNodeWithText("Tenho um convite").performScrollTo().performClick()
        compose.onNodeWithText("Código do convite").performScrollTo().assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signingOutAgainShowsAnEmptyForm() {
        var state by mutableStateOf<AppUiState>(AppUiState.SignedOut)
        compose.activity.setContent { BeverageInventoryTheme(darkTheme = false) { BeverageInventoryApp(state) } }
        compose.onNodeWithText("Usuário").performTextInput("ana")

        compose.runOnIdle { state = signedIn }
        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
        compose.runOnIdle { state = AppUiState.SignedOut }

        compose.onNodeWithText("ana").assertDoesNotExist()
    }

    private val signedIn = AppUiState.SignedIn("1c1f8a52-3f0e-4a51-9d3b-0b6f6f1f2a10", SessionFakes.USERNAME, isManager = false)

    private fun show(state: AppUiState) {
        compose.activity.setContent {
            BeverageInventoryTheme(darkTheme = false) {
                BeverageInventoryApp(state)
            }
        }
    }
}
