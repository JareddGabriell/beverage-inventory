package app.beverageinventory.product

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.PackageType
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
        type("Unidades por conjunto", "6")

        assertThat(events).containsExactly("name Suco de uva", "description Garrafa", "units 6")
    }

    @Test
    fun theTypeIsPickedFromAList() {
        show(ProductEditorUiState())
        for (name in TYPES) compose.onNodeWithText(name).assertDoesNotExist()

        for (name in TYPES) {
            typeField().performScrollTo().performClick()
            option(name).assertIsDisplayed().performClick()
            // The list closes, and the field shows what was picked.
            compose.onNodeWithText(name).assert(hasText("Tipo"))
        }

        assertThat(events).containsExactly("type BOX", "type BUNDLE", "type CRATE", "type UNIT")
    }

    /** With the actions a screen reader uses, not with touches. */
    @Test
    fun aScreenReaderReachesTheList() {
        show(ProductEditorUiState())

        typeField()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
            .performSemanticsAction(SemanticsActions.OnClick)
        for (name in TYPES) option(name).assertIsDisplayed()
        option("Fardo").performSemanticsAction(SemanticsActions.OnClick)

        assertThat(events).containsExactly("type BUNDLE")
    }

    @Test
    fun theUnitsOfASingleUnitAreLockedAndSayWhy() {
        show(ProductEditorUiState(name = "Suco de uva", packageType = PackageType.UNIT, unitsPerPackage = "1"))

        compose.onNodeWithText("Unidades por conjunto").performScrollTo().assert(hasText("1")).assertIsNotEnabled()
        shows("Vendido por unidade: sempre 1.")
    }

    @Test
    fun theUnitsOfAnotherTypeAreOpen() {
        show(ProductEditorUiState(name = "Suco de uva", packageType = PackageType.BOX, unitsPerPackage = "1"))

        compose.onNodeWithText("Unidades por conjunto").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Vendido por unidade: sempre 1.", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theTypeWaitsForTheProductToBeRead() {
        show(ProductEditorUiState(exists = true, loading = true))

        compose.onNodeWithText("Tipo").assertIsNotEnabled()
    }

    @Test
    fun theStockLevelsAreNotAsked() {
        show(ProductEditorUiState())

        compose.onNodeWithText("Estoque", substring = true).assertDoesNotExist()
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
    fun whatIsWrongWithThePackageTellsWhatToDo() {
        show(refused(ProductProblem.PackageTypeMissing, ProductProblem.UnitsPerPackageInvalid))

        shows("Escolha o tipo.")
        shows("Digite um número inteiro a partir de 1.")
    }

    /** The focus stays on the button, so without this nothing would be spoken after the tap. */
    @Test
    fun aScreenReaderHearsWhatWasRefused() {
        show(refused(ProductProblem.PackageTypeMissing, ProductProblem.UnitsPerPackageInvalid))

        assertAnnounced("Escolha o tipo.")
        assertAnnounced("Digite um número inteiro a partir de 1.")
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

    private fun typeField() = compose.onNode(hasText("Tipo") and hasClickAction())

    private fun option(name: String) = compose.onNode(hasText(name) and hasClickAction() and !hasText("Tipo"))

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
                    onPackageTypeChange = {
                        events += "type $it"
                        state = state.copy(packageType = it)
                    },
                    onUnitsPerPackageChange = {
                        events += "units $it"
                        state = state.copy(unitsPerPackage = it)
                    },
                    onSave = { events += "save" },
                    onDelete = { events += "delete" },
                    onConfirmDelete = { events += "confirm" },
                    onDismissDelete = { events += "dismiss" },
                ),
            )
        }
    }

    private companion object {
        val TYPES = listOf("Caixa", "Fardo", "Engradado", "Unidade")
    }
}
