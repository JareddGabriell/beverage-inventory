package app.beverageinventory.product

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
import app.beverageinventory.domain.ProductProblem
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The product editor, stateless: what it shows and what it reports. */
@RunWith(AndroidJUnit4::class)
class ProductEditorScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Test
    fun eachFieldReportsWhatIsTyped() {
        show(ProductEditorUiState())

        type("Nome", "Suco de uva")
        type("Descrição", "Garrafa")
        type("Conjunto", "6")
        type("Estoque mínimo", "10")
        type("Estoque ideal", "24")

        assertThat(events).containsExactly("name Suco de uva", "description Garrafa", "units 6", "minimum 10", "target 24")
    }

    /** The text recorded in #41, word for word. */
    @Test
    fun theConjuntoIsExplained() {
        show(ProductEditorUiState())

        shows("Conjunto: como o fornecedor vende (caixa, fardo, engradado). Use 1 para itens vendidos por unidade.")
    }

    @Test
    fun aProductNeedsAName() {
        show(ProductEditorUiState())

        compose.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun aProductWithANameCanBeSaved() {
        show(ProductEditorUiState(name = "Suco de uva"))

        compose.onNodeWithText("Salvar").performScrollTo().assertIsEnabled().performClick()

        assertThat(events).containsExactly("save")
    }

    @Test
    fun numbersThatAreNotWholeTellWhatToType() {
        show(refused(ProductProblem.UnitsPerPackageInvalid, ProductProblem.MinimumInvalid))

        shows("Digite um número inteiro a partir de 1. Use 1 para itens vendidos por unidade.")
        shows("Digite um número inteiro a partir de 0.")
    }

    @Test
    fun aTargetThatIsNotWholeTellsWhatToType() {
        show(refused(ProductProblem.TargetInvalid))

        shows("Digite um número inteiro a partir de 0.")
    }

    @Test
    fun aMissingMinimumAsksForBothOrNone() {
        show(refused(ProductProblem.MinimumMissing))

        shows("Falta o estoque mínimo. Preencha os dois ou nenhum.")
    }

    @Test
    fun aMissingTargetAsksForBothOrNone() {
        show(refused(ProductProblem.TargetMissing))

        shows("Falta o estoque ideal. Preencha os dois ou nenhum.")
    }

    @Test
    fun aMinimumAboveTheTargetIsExplained() {
        show(refused(ProductProblem.MinimumAboveTarget))

        shows("O mínimo não pode ser maior que o ideal.")
    }

    /** The focus stays on the button, so without this nothing would be spoken after the tap. */
    @Test
    fun aScreenReaderHearsWhatWasRefused() {
        show(refused(ProductProblem.MinimumAboveTarget))

        assertAnnounced("O mínimo não pode ser maior que o ideal.")
    }

    @Test
    fun aProductDeletedMeanwhileIsNotSavedAndSaysSo() {
        show(ProductEditorUiState(name = "Suco de uva", productDeleted = true))

        shows("Este produto foi excluído em outro aparelho. As alterações não foram salvas.")
        assertAnnounced("Este produto foi excluído em outro aparelho. As alterações não foram salvas.")
        compose.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun aProductOfASupplierDeletedMeanwhileIsNotSavedAndSaysSo() {
        show(ProductEditorUiState(name = "Suco de uva", supplierDeleted = true))

        shows("O fornecedor deste produto foi excluído em outro aparelho. O produto não foi salvo.")
        compose.onNodeWithText("Salvar").assertIsNotEnabled()
    }

    @Test
    fun theDeleteOfAnExistingProductIsAskedFor() {
        show(ProductEditorUiState(exists = true, name = "Suco de uva"))
        compose.onNodeWithText("Excluir este produto?").assertDoesNotExist()

        compose.onNodeWithText("Excluir produto").performScrollTo().performClick()

        assertThat(events).containsExactly("delete")
    }

    @Test
    fun aNewProductHasNoDelete() {
        show(ProductEditorUiState(name = "Suco de uva"))

        compose.onNodeWithText("Excluir produto").assertDoesNotExist()
    }

    @Test
    fun theConfirmationSaysThatTheCountsStay() {
        show(ProductEditorUiState(exists = true, name = "Suco de uva", confirmingDelete = true))

        compose.onNodeWithText("Excluir este produto?").assertIsDisplayed()
        compose.onNodeWithText("As contagens já feitas continuam no histórico.").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Excluir").performClick()

        assertThat(events).containsExactly("dismiss", "confirm")
    }

    private fun refused(vararg problems: ProductProblem) =
        ProductEditorUiState(name = "Suco de uva", problems = problems.toSet())

    private fun type(label: String, text: String) =
        compose.onNode(hasSetTextAction() and hasText(label)).performScrollTo().performTextInput(text)

    private fun shows(text: String) {
        compose.onNode(hasText(text) and !hasSetTextAction(), useUnmergedTree = true).performScrollTo().assertIsDisplayed()
    }

    private fun assertAnnounced(text: String) {
        compose.onNode(hasText(text) and !hasSetTextAction(), useUnmergedTree = true)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    /** Keeps what is typed, as the ViewModel does: a field whose text is not kept reports the old one again. */
    private fun show(initial: ProductEditorUiState) = compose.setContent {
        var state by remember { mutableStateOf(initial) }
        BeverageInventoryTheme {
            ProductEditorScreen(
                state,
                ProductEditorActions(
                    onNameChange = {
                        events += "name $it"
                        state = state.copy(name = it)
                    },
                    onDescriptionChange = {
                        events += "description $it"
                        state = state.copy(description = it)
                    },
                    onUnitsPerPackageChange = {
                        events += "units $it"
                        state = state.copy(unitsPerPackage = it)
                    },
                    onMinimumChange = {
                        events += "minimum $it"
                        state = state.copy(minimum = it)
                    },
                    onTargetChange = {
                        events += "target $it"
                        state = state.copy(target = it)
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
