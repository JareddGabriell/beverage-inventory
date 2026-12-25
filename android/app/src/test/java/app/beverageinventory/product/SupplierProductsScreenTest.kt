package app.beverageinventory.product

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.StockLevels
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isLessThanOrEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The products of a supplier: what each role reads and can do. */
@RunWith(AndroidJUnit4::class)
class SupplierProductsScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()
    private val aurora = SupplierItem(UUID.randomUUID(), "Distribuidora Aurora", "(11) 90000-0000", "Entrega às terças")
    private val juice = ProductItem(UUID.randomUUID(), "Suco de uva", "Garrafa de 1 litro", 6, StockLevels(10, 24))

    @Test
    fun staffReadsTheSupplierAndItsProductsAndCannotChangeThem() {
        show(isManager = false, juice)

        for (text in listOf("Distribuidora Aurora", "(11) 90000-0000", "Entrega às terças")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onNodeWithText("Suco de uva", substring = true).assertIsDisplayed().assertHasNoClickAction()
        for (text in listOf("Garrafa de 1 litro", "Conjunto de 6 unidades", "Mínimo 10 · Ideal 24")) {
            compose.onNodeWithText(text, substring = true).assertIsDisplayed()
        }
        compose.onNodeWithText("Editar fornecedor").assertDoesNotExist()
        compose.onNodeWithText("Novo produto").assertDoesNotExist()
    }

    @Test
    fun aProductWithoutStockLevelsSaysNothingAboutThem() {
        show(isManager = false, juice.copy(description = null, unitsPerPackage = 1, stockLevels = null))

        compose.onNodeWithText("Conjunto de 1 unidade", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Mínimo", substring = true).assertDoesNotExist()
    }

    @Test
    fun theManagerOpensAProductTheSupplierAndANewProduct() {
        show(isManager = true, juice)

        compose.onNodeWithText("Suco de uva", substring = true).performClick()
        compose.onNodeWithText("Editar fornecedor").performClick()
        compose.onNodeWithText("Novo produto").performClick()

        assertThat(events).containsExactly(juice.id, "supplier", "new")
    }

    @Test
    fun anEmptyListTellsTheManagerHowToStart() {
        show(isManager = true)

        compose.onNodeWithText("Nenhum produto ainda. Toque em “Novo produto” para cadastrar o primeiro.").assertIsDisplayed()
    }

    @Test
    fun anEmptyListTellsStaffWhoFillsIt() {
        show(isManager = false)

        compose.onNodeWithText("Nenhum produto ainda. O cadastro é feito pelo gerente.").assertIsDisplayed()
    }

    /** It would flash on every opening of the screen. */
    @Test
    fun aListThatIsStillBeingReadDoesNotSayThatItIsEmpty() {
        compose.setContent { Themed(SupplierProductsUiState(supplier = null), isManager = false) }

        compose.onNodeWithText("Nenhum produto ainda.", substring = true).assertDoesNotExist()
    }

    @Test
    fun theLastProductScrollsClearOfTheAddButton() {
        val products = List(30) { ProductItem(UUID.randomUUID(), "Produto $it", null, 6, null) }
        show(isManager = true, *products.toTypedArray())

        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(30)
        list.performTouchInput { swipeUp() }

        val last = compose.onNodeWithText("Produto 29", substring = true).getBoundsInRoot()
        val button = compose.onNodeWithText("Novo produto").getBoundsInRoot()
        assertThat(last.bottom.value).isLessThanOrEqualTo(button.top.value)
    }

    private fun show(isManager: Boolean, vararg products: ProductItem) =
        compose.setContent { Themed(SupplierProductsUiState(aurora, products.toList()), isManager) }

    @Composable
    private fun Themed(state: SupplierProductsUiState, isManager: Boolean) = BeverageInventoryTheme {
        SupplierProductsScreen(
            state,
            isManager,
            SupplierProductsActions(
                onEditSupplier = { events += "supplier" },
                onNew = { events += "new" },
                onEdit = { events += it },
            ),
        )
    }
}
