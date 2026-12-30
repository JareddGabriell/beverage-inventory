package app.beverageinventory.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The texts and the actions of the products a report left out, in pt-BR (#135). */
@RunWith(AndroidJUnit4::class)
class AddProductScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val searches = mutableListOf<String>()
    private val picked = mutableListOf<UUID>()

    private val juice = LeftOutProduct(UUID.randomUUID(), "Suco de uva", "Aurora")
    private val water = LeftOutProduct(UUID.randomUUID(), "Água com gás", supplier = null)

    @Test
    fun aTapOnAProductPicksIt() {
        show(AddProductUiState(listOf(water, juice)))

        compose.onNodeWithText("Água com gás").assertIsDisplayed()
        compose.onNodeWithText("Aurora").assertIsDisplayed()
        compose.onNodeWithText("Suco de uva").performClick()

        assertThat(picked).containsExactly(juice.id)
    }

    @Test
    fun theSearchHidesTheOtherProductsAndCanBeCleared() {
        show(AddProductUiState(listOf(water, juice), search = "agua"))

        compose.onNodeWithText("Água com gás").assertIsDisplayed()
        compose.onNodeWithText("Suco de uva").assertDoesNotExist()
        compose.onNodeWithContentDescription("Limpar busca").performClick()

        assertThat(searches).containsExactly("")
    }

    @Test
    fun aSearchThatFindsNothingSaysSo() {
        show(AddProductUiState(listOf(juice), search = "vinho"))

        compose.onNodeWithText("Nenhum produto com esse nome.").assertIsDisplayed()
    }

    @Test
    fun aReportWithEveryProductSaysSoWithoutASearch() {
        show(AddProductUiState(emptyList()))

        compose.onNodeWithText("Todos os produtos já estão neste relatório.").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    /** It would flash on every opening. */
    @Test
    fun productsStillBeingReadDoNotSayThatThereIsNone() {
        show(AddProductUiState())

        compose.onNodeWithText("Todos os produtos já estão neste relatório.").assertDoesNotExist()
    }

    @Test
    fun typingSearches() {
        show(AddProductUiState(listOf(juice)))

        compose.onNode(hasSetTextAction()).performTextInput("s")

        assertThat(searches).containsExactly("s")
    }

    private fun show(state: AddProductUiState) = compose.setContent {
        BeverageInventoryTheme { AddProductScreen(state, onSearchChange = { searches += it }, onPick = { picked += it }) }
    }
}
