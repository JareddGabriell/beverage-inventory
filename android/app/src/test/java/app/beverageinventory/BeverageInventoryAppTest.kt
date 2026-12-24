package app.beverageinventory

import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.session.AppUiState
import app.beverageinventory.ui.theme.BeverageInventoryTheme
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
    fun signedInShowsTheAppWithTheName() {
        show(AppUiState.SignedIn(SessionFakes.NAME))

        compose.onNodeWithText("Olá, ${SessionFakes.NAME}").assertIsDisplayed()
        compose.onNodeWithText("Entrar").assertDoesNotExist()
    }

    @Test
    fun whileTheSessionIsReadNeitherShows() {
        show(AppUiState.Loading)

        compose.onNodeWithText("Entrar").assertDoesNotExist()
        compose.onNodeWithText("Olá", substring = true).assertDoesNotExist()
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
        compose.onNodeWithText("Em breve.").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signingOutAgainShowsAnEmptyForm() {
        var state by mutableStateOf<AppUiState>(AppUiState.SignedOut)
        compose.activity.setContent { BeverageInventoryTheme(darkTheme = false) { BeverageInventoryApp(state) } }
        compose.onNodeWithText("Usuário").performTextInput("ana")

        compose.runOnIdle { state = AppUiState.SignedIn(SessionFakes.NAME) }
        compose.onNodeWithText("Olá, ${SessionFakes.NAME}").assertIsDisplayed()
        compose.runOnIdle { state = AppUiState.SignedOut }

        compose.onNodeWithText("ana").assertDoesNotExist()
    }

    private fun show(state: AppUiState) {
        compose.activity.setContent {
            BeverageInventoryTheme(darkTheme = false) {
                BeverageInventoryApp(state)
            }
        }
    }
}
