package app.beverageinventory.session

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The warning of a sign-out with items still to be sent. */
@RunWith(AndroidJUnit4::class)
class SignOutDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun oneItemIsInTheSingular() {
        show(pending = 1)

        compose.onNodeWithText("Sair com itens pendentes?").assertIsDisplayed()
        compose.onNodeWithText("1 item ainda não foi enviado.", substring = true).assertIsDisplayed()
    }

    @Test
    fun severalItemsAreInThePlural() {
        show(pending = 3)

        compose.onNodeWithText("3 itens ainda não foram enviados.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("continuam guardados neste aparelho", substring = true).assertIsDisplayed()
    }

    @Test
    fun eachButtonDoesWhatItSays() {
        show(pending = 3)

        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Sair").performClick()

        assertThat(events).containsExactly("dismiss", "confirm")
    }

    private fun show(pending: Int) = compose.setContent {
        BeverageInventoryTheme {
            SignOutDialog(pending, onConfirm = { events += "confirm" }, onDismiss = { events += "dismiss" })
        }
    }
}
