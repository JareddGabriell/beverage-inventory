package app.beverageinventory.order

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.history.CountHistoryUiState
import app.beverageinventory.history.HistoryItem
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Pedidos tab: the counts an order can start from (#121). */
@RunWith(AndroidJUnit4::class)
class OrdersScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<UUID>()

    @Test
    fun eachCountShowsWhenAndByWhomAndATapOpensIt() {
        val newest = HistoryItem(UUID.randomUUID(), "bia", "14/03/2026 12:00", itemCount = 3, hasNotes = false)
        val older = HistoryItem(UUID.randomUUID(), "davi", "13/03/2026 09:30", itemCount = 1, hasNotes = false)
        show(CountHistoryUiState(listOf(newest, older)))

        compose.onNodeWithText("Toque na contagem que serve de base para o pedido.").assertIsDisplayed()
        for (text in listOf("14/03/2026 12:00", "bia", "3 produtos", "davi", "1 produto")) {
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
        }
        compose.onNodeWithText("13/03/2026 09:30").performClick()

        assertThat(opened).containsExactly(older.id)
    }

    @Test
    fun withoutACountItSaysWhereToMakeOne() {
        show(CountHistoryUiState(emptyList()))

        compose.onNodeWithText("Nenhuma contagem ainda.", substring = true).assertIsDisplayed()
    }

    /** It would flash on every opening of the tab. */
    @Test
    fun countsStillBeingReadDoNotSayThatThereIsNone() {
        show(CountHistoryUiState())

        compose.onNodeWithText("Nenhuma contagem ainda.", substring = true).assertDoesNotExist()
    }

    private fun show(state: CountHistoryUiState) =
        compose.setContent { BeverageInventoryTheme { OrdersScreen(state, onOpen = { opened += it }) } }
}
