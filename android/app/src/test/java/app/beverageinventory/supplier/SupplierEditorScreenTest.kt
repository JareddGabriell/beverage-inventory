package app.beverageinventory.supplier

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The supplier editor, stateless: what it shows and what it reports. */
@RunWith(AndroidJUnit4::class)
class SupplierEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun eachFieldReportsWhatIsTyped() {
        show(SupplierEditorUiState())

        compose.onNodeWithText("Nome").performTextInput("Aurora")
        compose.onNodeWithText("WhatsApp").performTextInput("11")
        compose.onNodeWithText("Observações").performTextInput("Entrega")

        assertThat(events).containsExactly("name Aurora", "whatsapp 11", "notes Entrega")
    }

    @Test
    fun aNewSupplierNeedsANameAndCannotBeDeleted() {
        show(SupplierEditorUiState())

        compose.onNodeWithText("Salvar").assertIsNotEnabled()
        compose.onNodeWithText("Excluir fornecedor").assertDoesNotExist()
    }

    @Test
    fun aSupplierWithANameCanBeSaved() {
        show(SupplierEditorUiState(name = "Aurora"))

        compose.onNodeWithText("Salvar").performScrollTo().assertIsEnabled().performClick()

        assertThat(events).containsExactly("save")
    }

    @Test
    fun aRefusedNumberTellsWhatToType() {
        show(SupplierEditorUiState(name = "Aurora", whatsapp = "90000-0000", whatsappRefused = true))

        compose.onNodeWithText("Número inválido.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Opcional.", substring = true).assertDoesNotExist()
    }

    /** The focus stays on the button, so without this nothing would be spoken after the tap. */
    @Test
    fun aScreenReaderHearsThatTheNumberWasRefused() {
        show(SupplierEditorUiState(name = "Aurora", whatsapp = "90000-0000", whatsappRefused = true))

        compose.onNode(hasText("Número inválido.", substring = true) and !hasSetTextAction(), useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    @Test
    fun theDeleteOfAnExistingSupplierIsAskedFor() {
        show(SupplierEditorUiState(exists = true, name = "Aurora"))
        compose.onNodeWithText("Excluir este fornecedor?").assertDoesNotExist()

        compose.onNodeWithText("Excluir fornecedor").performScrollTo().performClick()

        assertThat(events).containsExactly("delete")
    }

    @Test
    fun theConfirmationSaysThatTheProductsGoToo() {
        show(SupplierEditorUiState(exists = true, name = "Aurora", confirmingDelete = true))

        compose.onNodeWithText("Os produtos dele também serão excluídos.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Excluir").performClick()

        assertThat(events).containsExactly("dismiss", "confirm")
    }

    /** Regression test for #64: the save used to bring the supplier back. */
    @Test
    fun aSupplierDeletedOnAnotherPhoneIsNotSavedAndSaysSo() {
        show(SupplierEditorUiState(name = "Aurora", deletedElsewhere = true))

        compose.onNodeWithText("Este fornecedor foi excluído em outro aparelho. As alterações não foram salvas.")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    /** Keeps what is typed, as the ViewModel does: a field whose text is not kept reports the old one again. */
    private fun show(initial: SupplierEditorUiState) = compose.setContent {
        var state by remember { mutableStateOf(initial) }
        BeverageInventoryTheme {
            SupplierEditorScreen(
                state,
                SupplierEditorActions(
                    onNameChange = {
                        events += "name $it"
                        state = state.copy(name = it)
                    },
                    onWhatsappChange = {
                        events += "whatsapp $it"
                        state = state.copy(whatsapp = it)
                    },
                    onNotesChange = {
                        events += "notes $it"
                        state = state.copy(notes = it)
                    },
                    onSave = { events += "save" },
                    onDelete = { events += "delete" },
                    onConfirmDelete = { events += "confirm" },
                    onDismissDelete = { events += "dismiss" },
                ),
            )
        }
    }
}
