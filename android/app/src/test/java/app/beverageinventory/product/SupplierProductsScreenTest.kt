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
import app.beverageinventory.domain.PackageType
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
    private val juice = ProductItem(UUID.randomUUID(), "Suco de uva", "Garrafa de 1 litro", PackageType.BOX, 12)

    @Test
    fun staffReadsTheSupplierAndItsProductsAndCannotChangeThem() {
        show(isManager = false, juice)

        for (text in listOf("Distribuidora Aurora", "(11) 90000-0000", "Entrega às terças")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onNodeWithText("Suco de uva", substring = true).assertIsDisplayed().assertHasNoClickAction()
        for (text in listOf("Garrafa de 1 litro", "Caixa com 12")) {
            compose.onNodeWithText(text, substring = true).assertIsDisplayed()
        }
        compose.onNodeWithText("Editar fornecedor").assertDoesNotExist()
        compose.onNodeWithText("Novo produto").assertDoesNotExist()
    }

    /** A single unit always holds 1, so its number would say nothing. */
    @Test
    fun eachProductShowsItsTypeAndItsUnits() {
        val packages = listOf(
            PackageType.BOX to 12,
            PackageType.BUNDLE to 6,
            PackageType.CRATE to 24,
            PackageType.UNIT to 1,
        ).map { (type, units) -> ProductItem(UUID.randomUUID(), type.name, null, type, units) }
        show(isManager = false, *packages.toTypedArray())

        for (text in listOf("Caixa com 12", "Fardo com 6", "Engradado com 24", "Unidade")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onNodeWithText("Conjunto", substring = true).assertDoesNotExist()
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
        val products = List(30) { ProductItem(UUID.randomUUID(), "Produto $it", null, PackageType.BOX, 6) }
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
