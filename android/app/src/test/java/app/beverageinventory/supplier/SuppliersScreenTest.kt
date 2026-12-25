package app.beverageinventory.supplier

import androidx.compose.runtime.Composable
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
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isLessThanOrEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Fornecedores tab: what each role reads and can do. */
@RunWith(AndroidJUnit4::class)
class SuppliersScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()
    private val aurora =
        SupplierItem(UUID.randomUUID(), "Distribuidora Aurora", "(11) 90000-0000", "Entrega às terças")

    @Test
    fun staffReadsTheSuppliersAndCannotChangeThem() {
        show(isManager = false, aurora)

        compose.onNodeWithText("Distribuidora Aurora", substring = true).assertIsDisplayed()
        compose.onNodeWithText("(11) 90000-0000", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Entrega às terças", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Novo fornecedor").assertDoesNotExist()
    }

    @Test
    fun aTapOfTheManagerOpensTheSupplier() {
        show(isManager = true, aurora)

        compose.onNodeWithText("Distribuidora Aurora", substring = true).performClick()

        assertThat(events).containsExactly(aurora.id)
    }

    /** Its products are under it, and staff reads them too (#64). */
    @Test
    fun aTapOfStaffOpensTheSupplier() {
        show(isManager = false, aurora)

        compose.onNodeWithText("Distribuidora Aurora", substring = true).performClick()

        assertThat(events).containsExactly(aurora.id)
    }

    @Test
    fun theManagerCanAddASupplier() {
        show(isManager = true, aurora)

        compose.onNodeWithText("Novo fornecedor").performClick()

        assertThat(events).containsExactly("new")
    }

    @Test
    fun anEmptyListTellsTheManagerHowToStart() {
        show(isManager = true)

        compose.onNodeWithText("Nenhum fornecedor ainda.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Novo fornecedor").assertIsDisplayed()
    }

    @Test
    fun anEmptyListTellsStaffWhoFillsIt() {
        show(isManager = false)

        compose.onNodeWithText("Nenhum fornecedor ainda. O cadastro é feito pelo gerente.").assertIsDisplayed()
    }

    /** It would flash on every opening of the app. */
    @Test
    fun aListThatIsStillBeingReadDoesNotSayThatItIsEmpty() {
        compose.setContent { Themed(SuppliersUiState(suppliers = null), isManager = false) }

        compose.onNodeWithText("Nenhum fornecedor ainda.", substring = true).assertDoesNotExist()
    }

    @Test
    fun theLastSupplierScrollsClearOfTheAddButton() {
        val items = List(30) { SupplierItem(UUID.randomUUID(), "Fornecedor $it", null, null) }
        show(isManager = true, *items.toTypedArray())

        val list = compose.onNode(hasScrollToIndexAction())
        list.performScrollToIndex(29)
        list.performTouchInput { swipeUp() }

        val last = compose.onNodeWithText("Fornecedor 29").getBoundsInRoot()
        val button = compose.onNodeWithText("Novo fornecedor").getBoundsInRoot()
        assertThat(last.bottom.value).isLessThanOrEqualTo(button.top.value)
    }

    private fun show(isManager: Boolean, vararg suppliers: SupplierItem) =
        compose.setContent { Themed(SuppliersUiState(suppliers.toList()), isManager) }

    @Composable
    private fun Themed(state: SuppliersUiState, isManager: Boolean) = BeverageInventoryTheme {
        SuppliersScreen(state, isManager, onNew = { events += "new" }, onOpen = { events += it })
    }
}
