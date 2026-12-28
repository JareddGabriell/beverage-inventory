package app.beverageinventory.history

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The texts of a count of the history, in pt-BR (#66). */
@RunWith(AndroidJUnit4::class)
class CountDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aCountSaysItsSupplierAuthorTimeQuantitiesAndNotes() {
        show(
            products = listOf(
                CountedProduct(UUID.randomUUID(), "Suco de uva", units = 12, note = "2 trincadas"),
                CountedProduct(UUID.randomUUID(), "Água com gás", units = 0, note = null),
            ),
        )

        compose.onNodeWithText("Distribuidora Aurora").assertIsDisplayed()
        compose.onNodeWithText("Bruno Lima · 14/03/2026 09:00").assertIsDisplayed()
        compose.onNodeWithText("Suco de uva").assertIsDisplayed()
        compose.onNodeWithText("12 un").assertIsDisplayed()
        compose.onNodeWithText("2 trincadas").assertIsDisplayed()
        compose.onNodeWithText("Água com gás").assertIsDisplayed()
        compose.onNodeWithText("0 un").assertIsDisplayed()
    }

    @Test
    fun aCountTheServerHasIsSent() {
        show(status = SendStatus.Sent)

        compose.onNodeWithText("Enviada ao servidor").assertIsDisplayed()
    }

    @Test
    fun aCountThatWaitsIsPending() {
        show(status = SendStatus.Pending)

        compose.onNodeWithText("Aguardando envio").assertIsDisplayed()
    }

    @Test
    fun aRejectedCountShowsTheReasonInPortuguese() {
        show(status = SendStatus.Rejected("UNKNOWN_PRODUCT"))

        compose.onNodeWithText("Recusada pelo servidor").assertIsDisplayed()
        compose.onNodeWithText("Um dos produtos não existe no servidor.").assertIsDisplayed()
    }

    @Test
    fun whatThisPhoneDoesNotKnowIsSaidSo() {
        show(supplier = null, author = null, products = listOf(CountedProduct(UUID.randomUUID(), name = null, units = 3, note = null)))

        compose.onNodeWithText("Fornecedor desconhecido").assertIsDisplayed()
        compose.onNodeWithText("Autor desconhecido · 14/03/2026 09:00").assertIsDisplayed()
        compose.onNodeWithText("Produto desconhecido").assertIsDisplayed()
    }

    /** Read-only: a correction is a new count. */
    @Test
    fun nothingOnTheScreenCanBeTapped() {
        show(status = SendStatus.Rejected("NO_ITEMS"))

        compose.onNodeWithText("Distribuidora Aurora").assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    private fun show(
        supplier: String? = "Distribuidora Aurora",
        author: String? = "Bruno Lima",
        status: SendStatus = SendStatus.Sent,
        products: List<CountedProduct> = listOf(CountedProduct(UUID.randomUUID(), "Suco de uva", units = 12, note = null)),
    ) = compose.setContent {
        BeverageInventoryTheme {
            CountDetailScreen(CountDetailUiState(CountDetail(supplier, author, "14/03/2026 09:00", status, products)))
        }
    }
}
