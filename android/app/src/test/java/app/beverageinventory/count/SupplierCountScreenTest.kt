package app.beverageinventory.count

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The count of a supplier: what each product shows and what can be typed. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class SupplierCountScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()
    private val juice = CountItem(UUID.randomUUID(), "Suco de uva", "Garrafa de 1 litro", unitsPerPackage = 6)
    private val water = CountItem(UUID.randomUUID(), "Água com gás", null, unitsPerPackage = 12)

    @Test
    fun aProductShowsItsLastCountAndTheLowStockAlert() {
        show(juice.copy(lastCount = PreviousCount(7, "14/03/2026 12:00"), reachedMinimum = 10))

        for (text in listOf(
            "Aurora",
            "Suco de uva",
            "Garrafa de 1 litro",
            "Última contagem: 7 un em 14/03/2026 12:00",
            "Estoque baixo: o mínimo é 10 un",
        )) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun aProductNeverCountedSaysSoAndHasNoAlert() {
        show(juice)

        compose.onNodeWithText("Nunca contado").assertIsDisplayed()
        compose.onNodeWithText("Estoque baixo", substring = true).assertDoesNotExist()
    }

    @Test
    fun theUnitsThePackageAndTheNoteBelongToTheirProduct() {
        show(juice, water.copy(note = ""))

        compose.onAllNodes(field("Unidades")).onFirst().performTextInput("7")
        compose.onNodeWithText("+1 conjunto (12)").performClick()
        compose.onNodeWithText("Adicionar observação").performClick()
        compose.onNode(field("Observação")).performTextInput("1 trincada")

        assertThat(events).containsExactly(juice.productId to "7", water.productId, "note" to juice.productId, water.productId to "1 trincada")
    }

    /** Otherwise "9", one more package and "0" would be 105 and not 150: a wrong count, and nobody would notice. */
    @Test
    fun typingGoesOnAfterTheUnitsOfAPackage() {
        show(juice, water)
        val field = compose.onAllNodes(field("Unidades")).onFirst()
        field.performTextInput("9")
        compose.onNodeWithText("+1 conjunto (6)").performClick()

        field.performTextInput("0")

        assertThat(events.last()).isEqualTo(juice.productId to "150")
    }

    /** The staff types one product after the other without leaving the keyboard. */
    @Test
    fun theKeyboardGoesFromTheUnitsOfOneProductToTheNext() {
        show(juice, water)
        val fields = compose.onAllNodes(field("Unidades"))
        fields[0].performClick()

        fields[0].performImeAction()

        fields[1].assertIsFocused()
    }

    @Test
    fun unitsThatCannotBeReadAreToldAtTheFieldAndAtTheButton() {
        show(juice.copy(units = "1,5", refused = true), water)

        compose.onNodeWithText("Digite um número inteiro a partir de 0.").assertIsDisplayed()
        compose.onNodeWithText("Confira as unidades", substring = true).assertIsDisplayed()
    }

    @Test
    fun aCountIsSavedOnceSomethingIsTyped() {
        show(juice.copy(units = "7"))

        compose.onNodeWithText("Salvar contagem").assertIsEnabled().performClick()

        assertThat(events).containsExactly("save")
    }

    @Test
    fun nothingTypedCannotBeSaved() {
        show(juice)

        compose.onNodeWithText("Salvar contagem").assertIsNotEnabled()
    }

    @Test
    fun anIncompleteCountIsConfirmedOrTakenBack() {
        show(state(juice.copy(units = "7"), water).copy(leftOut = 1))

        compose.onNodeWithText("Salvar contagem incompleta?").assertIsDisplayed()
        compose.onNodeWithText("1 produto está sem quantidade.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Salvar").performClick()

        assertThat(events).containsExactly("dismiss", "confirm")
    }

    @Test
    fun aSupplierWithoutProductsHasNothingToSave() {
        show(state())

        compose.onNodeWithText("Nenhum produto ainda.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Salvar contagem").assertDoesNotExist()
    }

    @Test
    fun aSupplierDeletedMeanwhileSaysThatNothingWasSaved() {
        show(state().copy(gone = true))

        compose.onNodeWithText("Este fornecedor foi excluído em outro aparelho.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Salvar contagem").assertDoesNotExist()
    }

    /** It would flash on every opening of the screen. */
    @Test
    fun aCountThatIsStillBeingReadDoesNotSayThatItIsEmpty() {
        show(SupplierCountUiState())

        compose.onNodeWithText("Nenhum produto ainda.", substring = true).assertDoesNotExist()
    }

    @Test
    fun theButtonIsBelowTheLastProductOfALongList() {
        show(state(*Array(30) { juice.copy(productId = UUID.randomUUID(), name = "Suco $it", units = "7") }))

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Salvar contagem"))

        compose.onNodeWithText("Suco 29").assertIsDisplayed()
        compose.onNodeWithText("Salvar contagem").assertIsDisplayed()
        assertThat(compose.onAllNodesWithText("Suco 0").fetchSemanticsNodes()).containsExactly()
    }

    private fun field(label: String) = hasSetTextAction() and hasText(label)

    private fun state(vararg items: CountItem) = SupplierCountUiState(supplierName = "Aurora", items = items.toList())

    private fun show(vararg items: CountItem) = show(state(*items))

    /** The units follow what is typed, as with the ViewModel: a field whose value does not follow tells its old one again. */
    private fun show(state: SupplierCountUiState) = compose.setContent {
        var shown by remember { mutableStateOf(state) }
        BeverageInventoryTheme {
            SupplierCountScreen(
                shown,
                SupplierCountActions(
                    onUnitsChange = { id, units ->
                        events += id to units
                        shown = shown.copy(items = shown.items.map { if (it.productId == id) it.copy(units = units) else it })
                    },
                    onAddPackage = { id ->
                        events += id
                        shown = shown.copy(
                            items = shown.items.map {
                                if (it.productId == id) it.copy(units = "${(it.units.toIntOrNull() ?: 0) + it.unitsPerPackage}") else it
                            },
                        )
                    },
                    onAddNote = { events += "note" to it },
                    onNoteChange = { id, note -> events += id to note },
                    onSave = { events += "save" },
                    onConfirmIncomplete = { events += "confirm" },
                    onDismissIncomplete = { events += "dismiss" },
                ),
            )
        }
    }
}
