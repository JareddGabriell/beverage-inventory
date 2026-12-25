package app.beverageinventory.count

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.supplier.SupplierItem
import app.beverageinventory.supplier.SuppliersUiState
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Contar tab: the supplier to count is picked here. */
@RunWith(AndroidJUnit4::class)
class CountSuppliersScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<UUID>()

    @Test
    fun aTapPicksTheSupplier() {
        val aurora = SupplierItem(UUID.randomUUID(), "Aurora", null, null)
        val boreal = SupplierItem(UUID.randomUUID(), "Boreal", null, null)
        show(SuppliersUiState(listOf(aurora, boreal)))

        compose.onNodeWithText("Escolha o fornecedor que você vai contar.").assertIsDisplayed()
        compose.onNodeWithText("Aurora").assertIsDisplayed()
        compose.onNodeWithText("Boreal").performClick()

        assertThat(opened).containsExactly(boreal.id)
    }

    @Test
    fun withoutSuppliersItSaysWhoAddsThem() {
        show(SuppliersUiState(emptyList()))

        compose.onNodeWithText("Nenhum fornecedor ainda.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Escolha o fornecedor que você vai contar.").assertDoesNotExist()
    }

    /** It would flash on every opening of the tab. */
    @Test
    fun aListThatIsStillBeingReadDoesNotSayThatItIsEmpty() {
        show(SuppliersUiState(suppliers = null))

        compose.onNodeWithText("Nenhum fornecedor ainda.", substring = true).assertDoesNotExist()
    }

    private fun show(state: SuppliersUiState) = compose.setContent {
        BeverageInventoryTheme { CountSuppliersScreen(state, onOpen = { opened += it }) }
    }
}
