package app.beverageinventory.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The texts and the actions of the edit of a product in a report, in pt-BR (#135). */
@RunWith(AndroidJUnit4::class)
class CountEditScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val typed = mutableListOf<String>()
    private var saves = 0

    private val state = CountEditUiState(loaded = true, product = "Suco de uva", current = 7)

    @Test
    fun itSaysTheProductAndItsUnitsAndSavesTheNewOnes() {
        show(state.copy(units = "12"))

        compose.onNodeWithText("Suco de uva").assertIsDisplayed()
        compose.onNodeWithText("Unidades atuais: 7").assertIsDisplayed()
        compose.onNodeWithText("Salvar").performClick()
        compose.onNode(hasSetTextAction()).performImeAction()

        assertThat(saves).isEqualTo(2)
    }

    @Test
    fun withoutUnitsThereIsNothingToSave() {
        show(state)

        compose.onNodeWithText("Salvar").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextInput("5")

        assertThat(typed).containsExactly("5")
    }

    @Test
    fun aProductThatTheReportDoesNotHaveSaysSo() {
        show(state.copy(current = null, units = "3"))

        compose.onNodeWithText("Ainda não está neste relatório.").assertIsDisplayed()
        compose.onNodeWithText("Salvar").assertIsEnabled()
    }

    @Test
    fun aNumberThatCannotBeReadIsRefusedInPortuguese() {
        show(state.copy(units = "1,5", refused = true))

        compose.onNodeWithText("Digite um número inteiro a partir de 0.", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aReportTheServerRefusedSaysWhyItCannotBeSaved() {
        show(state.copy(units = "12", reportRefused = true))

        compose.onNodeWithText("O servidor recusou este relatório. Ele não pode mais ser editado.").assertIsDisplayed()
        compose.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun aProductDeletedOnAnotherPhoneSaysWhyItCannotBeSaved() {
        show(state.copy(current = null, units = "12", productDeleted = true))

        compose.onNodeWithText("Este produto foi excluído em outro aparelho. As alterações não foram salvas.").assertIsDisplayed()
        compose.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun aProductThisPhoneDoesNotKnowIsSaidSo() {
        show(state.copy(product = null))

        compose.onNodeWithText("Produto desconhecido").assertIsDisplayed()
    }

    private fun show(state: CountEditUiState) = compose.setContent {
        BeverageInventoryTheme { CountEditScreen(state, onUnitsChange = { typed += it }, onSave = { saves++ }) }
    }
}
