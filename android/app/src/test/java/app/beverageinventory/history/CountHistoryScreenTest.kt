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
    fun aCountSaysItsTimeAuthorAndNumberOfItems() {
        show(item(author = "bruno", itemCount = 5))

        compose.onNodeWithText("14/03/2026 09:00").assertIsDisplayed()
        compose.onNodeWithText("bruno").assertIsDisplayed()
        compose.onNodeWithText("5 produtos").assertIsDisplayed()
    }

    @Test
    fun aCountWithNotesSaysSo() {
        show(item(itemCount = 1, hasNotes = true))

        compose.onNodeWithText("1 produto · com observações").assertIsDisplayed()
    }

    /** One without a start is from before the reports, and shows only its end. */
    @Test
    fun aReportSaysItsStartAndItsEndAndIsMarkedWhenEdited() {
        show(item(start = "14/03/2026 08:30", time = "09:00", edited = true))

        compose.onNodeWithText("14/03/2026 08:30 a 09:00").assertIsDisplayed()
        compose.onNodeWithText("Editado").assertIsDisplayed()
    }

    @Test
    fun aReportWithoutEditsHasNoMark() {
        show(item())

        compose.onNodeWithText("5 produtos").assertIsDisplayed()
        compose.onNodeWithText("Editado").assertDoesNotExist()
    }

    @Test
    fun whatThisPhoneDoesNotKnowIsSaidSo() {
        show(item(author = null))

        compose.onNodeWithText("Autor desconhecido").assertIsDisplayed()
    }

    @Test
    fun anEmptyHistorySaysWhereToCount() {
        show()

        compose.onNodeWithText("Nenhum relatório ainda. Faça a primeira contagem na aba “Contar”.").assertIsDisplayed()
    }

    @Test
    fun aTapOpensTheCount() {
        val count = item(time = "15/03/2026 10:30")
        show(item(), count)

        compose.onNodeWithText("15/03/2026 10:30").performClick()

        assertThat(opened).containsExactly(count.id)
    }

    private fun show(vararg items: HistoryItem) = compose.setContent {
        BeverageInventoryTheme { CountHistoryScreen(CountHistoryUiState(items.toList()), onOpen = { opened += it }) }
    }

    private fun item(
        author: String? = "bruno",
        time: String = "14/03/2026 09:00",
        itemCount: Int = 5,
        hasNotes: Boolean = false,
        start: String? = null,
        edited: Boolean = false,
    ) = HistoryItem(UUID.randomUUID(), author, time, itemCount, hasNotes, start, edited)
}
