package app.beverageinventory.history

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The texts of the history list, in pt-BR (#66). */
@RunWith(AndroidJUnit4::class)
class CountHistoryScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<UUID>()

    @Test
    fun aCountSaysItsSupplierAuthorTimeAndNumberOfItems() {
        show(item(supplier = "Distribuidora Aurora", author = "Bruno Lima", itemCount = 5))

        compose.onNodeWithText("Distribuidora Aurora").assertIsDisplayed()
        compose.onNodeWithText("Bruno Lima · 14/03/2026 09:00").assertIsDisplayed()
        compose.onNodeWithText("5 itens").assertIsDisplayed()
    }

    @Test
    fun aCountWithNotesSaysSo() {
        show(item(itemCount = 1, hasNotes = true))

        compose.onNodeWithText("1 item · com observações").assertIsDisplayed()
    }

    @Test
    fun whatThisPhoneDoesNotKnowIsSaidSo() {
        show(item(supplier = null, author = null))

        compose.onNodeWithText("Fornecedor desconhecido").assertIsDisplayed()
        compose.onNodeWithText("Autor desconhecido · 14/03/2026 09:00").assertIsDisplayed()
    }

    @Test
    fun anEmptyHistorySaysWhereToCount() {
        show()

        compose.onNodeWithText("Nenhuma contagem ainda. Faça a primeira na aba “Contar”.").assertIsDisplayed()
    }

    @Test
    fun aTapOpensTheCount() {
        val count = item(supplier = "Bebidas Boreal")
        show(item(), count)

        compose.onNodeWithText("Bebidas Boreal").performClick()

        assertThat(opened).containsExactly(count.id)
    }

    private fun show(vararg items: HistoryItem) = compose.setContent {
        BeverageInventoryTheme { CountHistoryScreen(CountHistoryUiState(items.toList()), onOpen = { opened += it }) }
    }

    private fun item(
        supplier: String? = "Distribuidora Aurora",
        author: String? = "Bruno Lima",
        itemCount: Int = 5,
        hasNotes: Boolean = false,
    ) = HistoryItem(UUID.randomUUID(), supplier, author, "14/03/2026 09:00", itemCount, hasNotes)
}
