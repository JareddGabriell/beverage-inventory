package app.beverageinventory.queue

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.R
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isEmpty
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The texts of the queue screen, in pt-BR (#62). */
@RunWith(AndroidJUnit4::class)
class DeviceQueueScreenTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun aPendingChangeSaysWhatItIsWhoMadeItAndWhen() {
        show(DeviceQueueUiState(pending = listOf(QueueItem(1, QueueItemKind.Count, name = null, "bruno", AT))))

        compose.onNodeWithText("Aguardando envio").assertIsDisplayed()
        compose.onNodeWithText("Contagem").assertIsDisplayed()
        compose.onNodeWithText("Estoque").assertIsDisplayed()
        compose.onNodeWithText("bruno · 14/03/2026 09:00").assertIsDisplayed()
    }

    @Test
    fun aDeletionSaysSo() {
        show(
            DeviceQueueUiState(
                pending = listOf(
                    QueueItem(1, QueueItemKind.SupplierDeletion, "Bebidas Boreal", "ana.souza", AT),
                    QueueItem(2, QueueItemKind.ProductDeletion, "Suco de uva", "ana.souza", AT),
                ),
            ),
        )

        compose.onNodeWithText("Fornecedor excluído").assertIsDisplayed()
        compose.onNodeWithText("Produto excluído").assertIsDisplayed()
    }

    @Test
    fun anEditAnOrderAndTheSettingsSaySo() {
        show(
            DeviceQueueUiState(
                pending = listOf(
                    QueueItem(1, QueueItemKind.CountEdit, "Suco de uva", "bruno", AT),
                    QueueItem(2, QueueItemKind.Order, "Bebidas Boreal", "ana.souza", AT),
                    QueueItem(3, QueueItemKind.Settings, name = null, "ana.souza", AT),
                ),
            ),
        )

        compose.onNodeWithText("Edição de contagem").assertIsDisplayed()
        compose.onNodeWithText("Pedido").assertIsDisplayed()
        compose.onNodeWithText("Configuração").assertIsDisplayed()
        compose.onNodeWithText("Cabeçalho do pedido").assertIsDisplayed()
    }

    @Test
    fun whatThisPhoneDoesNotKnowIsSaidSo() {
        show(DeviceQueueUiState(pending = listOf(QueueItem(1, QueueItemKind.Supplier, name = null, author = null, AT))))

        compose.onNodeWithText("Nome desconhecido").assertIsDisplayed()
        compose.onNodeWithText("Autor desconhecido · 14/03/2026 09:00").assertIsDisplayed()
    }

    @Test
    fun aRejectedChangeShowsTheReasonInPortuguese() {
        show(DeviceQueueUiState(pending = emptyList(), rejected = listOf(rejected("MIN_STOCK_ABOVE_TARGET"))))

        compose.onNodeWithText("Recusados pelo servidor").assertIsDisplayed()
        compose.onNodeWithText("Produto").assertIsDisplayed()
        compose.onNodeWithText("O estoque mínimo não pode ser maior que o ideal.").assertIsDisplayed()
    }

    @Test
    fun aReasonThisBuildDoesNotKnowStillSaysThatTheServerRefusedIt() {
        show(DeviceQueueUiState(pending = emptyList(), rejected = listOf(rejected("A_REASON_OF_A_LATER_SERVER"))))

        compose.onNodeWithText("O servidor recusou esta alteração.").assertIsDisplayed()
    }

    /**
     * The reasons POST /sync/push gives with forbidden and invalid (PushReason
     * on the server), and those of before #118 and #123, which a queue can still hold.
     */
    @Test
    fun everyReasonOfTheServerHasItsOwnText() {
        val reasons = listOf(
            "STAFF_CANNOT_EDIT_CATALOG", "MALFORMED_ITEM", "UPDATED_AT_IN_FUTURE", "DELETED_AT_IN_FUTURE",
            "COUNTED_AT_IN_FUTURE", "NAME_REQUIRED", "TEXT_TOO_LONG", "UNITS_PER_PACKAGE_BELOW_ONE", "UNIT_HOLDS_ONE",
            "STOCK_PAIR_INCOMPLETE", "MIN_STOCK_NEGATIVE", "MIN_STOCK_ABOVE_TARGET", "UNKNOWN_SUPPLIER",
            "SUPPLIER_DELETED", "NO_ITEMS", "QUANTITY_NEGATIVE", "PRODUCT_REPEATED", "UNKNOWN_AUTHOR",
            "UNKNOWN_PRODUCT", "PRODUCT_OF_ANOTHER_SUPPLIER", "ITEM_ID_IN_USE", "STAFF_CANNOT_CHANGE_SETTINGS",
            "STAFF_CANNOT_ORDER", "ONLY_AUTHOR_OR_MANAGER_EDITS", "SENT_BY_SOMEONE_ELSE", "EDITED_AT_IN_FUTURE",
            "ORDERED_AT_IN_FUTURE", "STARTED_AFTER_END", "TEXT_REQUIRED", "PACKAGES_BELOW_ONE", "UNKNOWN_COUNT",
        )

        val generic = reasons.filter { rejectionText(it) == R.string.rejection_other }

        assertThat(generic).isEmpty()
    }

    @Test
    fun aStuckPullIsToldAlsoWithAnEmptyQueue() {
        show(DeviceQueueUiState(pending = emptyList(), notReceivingSince = AT))

        compose.onNodeWithText("Este aparelho não está recebendo alterações").assertIsDisplayed()
        compose.onNodeWithText("Desde 14/03/2026 09:00", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Nada na fila", substring = true).assertIsDisplayed()
    }

    @Test
    fun anEmptyQueueSaysSo() {
        show(DeviceQueueUiState(pending = emptyList()))

        compose.onNodeWithText("Nada na fila. Tudo o que foi feito neste aparelho já está no servidor.").assertIsDisplayed()
        compose.onNodeWithText("Este aparelho não está recebendo alterações").assertDoesNotExist()
    }

    /** Read-only: nothing leaves the queue from here. */
    @Test
    fun nothingOnTheScreenCanBeTapped() {
        show(
            DeviceQueueUiState(
                pending = listOf(QueueItem(1, QueueItemKind.Count, name = null, "bruno", AT)),
                rejected = listOf(rejected("NO_ITEMS")),
                notReceivingSince = AT,
            ),
        )

        compose.onRoot().assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    private fun show(state: DeviceQueueUiState) = compose.setContent {
        BeverageInventoryTheme { DeviceQueueScreen(state) }
    }

    private fun rejected(reason: String) =
        QueueItem(9, QueueItemKind.Product, "Suco de uva", "ana.souza", AT, rejectionReason = reason)

    private companion object {
        const val AT = "14/03/2026 09:00"
    }
}
