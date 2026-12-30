package app.beverageinventory.history

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The texts of a count of the history, in pt-BR (#66). */
@RunWith(AndroidJUnit4::class)
class CountDetailScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val edited = mutableListOf<UUID>()
    private var added = 0

    @Test
    fun aCountSaysItsTimeAuthorQuantitiesAndNotes() {
        show(
            products = listOf(
                CountedProduct(UUID.randomUUID(), "Suco de uva", units = 12, note = "2 trincadas"),
                CountedProduct(UUID.randomUUID(), "Água com gás", units = 0, note = null),
            ),
        )

        compose.onNodeWithText("14/03/2026 09:00").assertIsDisplayed()
        compose.onNodeWithText("bruno").assertIsDisplayed()
        compose.onNodeWithText("Suco de uva").assertIsDisplayed()
        compose.onNodeWithText("12 un").assertIsDisplayed()
        compose.onNodeWithText("2 trincadas").assertIsDisplayed()
        compose.onNodeWithText("Água com gás").assertIsDisplayed()
        compose.onNodeWithText("0 un").assertIsDisplayed()
    }

    @Test
    fun aCountTheServerHasIsSent() {
        show(status = SendStatus.Sent)

        compose.onNodeWithText("Enviado ao servidor").assertIsDisplayed()
    }

    @Test
    fun aCountThatWaitsIsPending() {
        show(status = SendStatus.Pending)

        compose.onNodeWithText("Aguardando envio").assertIsDisplayed()
    }

    @Test
    fun aRejectedCountShowsTheReasonInPortuguese() {
        show(status = SendStatus.Rejected("UNKNOWN_PRODUCT"))

        compose.onNodeWithText("Recusado pelo servidor").assertIsDisplayed()
        compose.onNodeWithText("Um dos produtos não existe no servidor.").assertIsDisplayed()
    }

    @Test
    fun whatThisPhoneDoesNotKnowIsSaidSo() {
        show(author = null, products = listOf(CountedProduct(UUID.randomUUID(), name = null, units = 3, note = null)))

        compose.onNodeWithText("Autor desconhecido").assertIsDisplayed()
        compose.onNodeWithText("Produto desconhecido").assertIsDisplayed()
    }

    @Test
    fun aReportSaysItsStartAndItsEnd() {
        show(start = "14/03/2026 08:30", time = "09:00")

        compose.onNodeWithText("14/03/2026 08:30 a 09:00").assertIsDisplayed()
    }

    // The edits (#135).

    @Test
    fun eachEditSaysTheProductTheChangeTheAuthorAndTheTime() {
        show(edits = listOf(edit(old = 7, new = 12), edit(product = "Água com gás", author = null, old = null, new = 3)))

        compose.onNodeWithText("Edições").assertIsDisplayed()
        compose.onNodeWithText("De 7 para 12 un").assertIsDisplayed()
        compose.onNodeWithText("bia · 14/03/2026 10:00").assertIsDisplayed()
        compose.onNodeWithText("Adicionado com 3 un").assertIsDisplayed()
        compose.onNodeWithText("Autor desconhecido · 14/03/2026 10:00").assertIsDisplayed()
        // The server has both, as the report.
        compose.onNodeWithText("Aguardando envio").assertDoesNotExist()
    }

    @Test
    fun anEditThatWaitsAndOneThatWasRefusedSaySo() {
        show(edits = listOf(edit(status = SendStatus.Pending), edit(status = SendStatus.Rejected("EDITED_AT_IN_FUTURE"))))

        compose.onNodeWithText("Aguardando envio").assertIsDisplayed()
        compose.onNodeWithText("Recusada pelo servidor. As unidades não mudaram.").assertIsDisplayed()
        compose.onNodeWithText("A data e a hora deste aparelho estavam adiantadas.").assertIsDisplayed()
    }

    @Test
    fun aReportWithoutEditsDoesNotSpeakOfThem() {
        show(canEdit = true)

        compose.onNodeWithText("Suco de uva").assertIsDisplayed()
        compose.onNodeWithText("Edições").assertDoesNotExist()
    }

    @Test
    fun whoCanEditTapsAProductOrAddsOne() {
        val juice = CountedProduct(UUID.randomUUID(), "Suco de uva", units = 12, note = null)
        show(canEdit = true, products = listOf(juice))

        compose.onNodeWithText("Toque em um produto para corrigir as unidades.").assertIsDisplayed()
        compose.onNodeWithText("Suco de uva").performClick()
        compose.onNodeWithText("Adicionar produto").performClick()

        assertThat(edited).containsExactly(juice.id)
        assertThat(added).isEqualTo(1)
    }

    /** Other staff, and everyone in a report that the server refused. */
    @Test
    fun nothingCanBeTappedWithoutThePermissionToEdit() {
        show(status = SendStatus.Rejected("NO_ITEMS"), edits = listOf(edit()))

        compose.onNodeWithText("14/03/2026 09:00").assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
    }

    private fun edit(
        product: String? = "Suco de uva",
        author: String? = "bia",
        old: Int? = 7,
        new: Int = 12,
        status: SendStatus = SendStatus.Sent,
    ) = ReportEdit(UUID.randomUUID(), product, author, "14/03/2026 10:00", old, new, status)

    private fun show(
        author: String? = "bruno",
        time: String = "14/03/2026 09:00",
        start: String? = null,
        edits: List<ReportEdit> = emptyList(),
        canEdit: Boolean = false,
        status: SendStatus = SendStatus.Sent,
        products: List<CountedProduct> = listOf(CountedProduct(UUID.randomUUID(), "Suco de uva", units = 12, note = null)),
    ) = compose.setContent {
        BeverageInventoryTheme {
            CountDetailScreen(
                state = CountDetailUiState(CountDetail(author, time, status, products, start, edits, canEdit)),
                onEdit = { edited += it },
                onAddProduct = { added++ },
            )
        }
    }
}
