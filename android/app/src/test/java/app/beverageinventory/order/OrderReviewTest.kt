package app.beverageinventory.order

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The review of an order: one message for each supplier, and what each button does (#67, #121). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h1200dp")
class OrderReviewTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()

    /** What the screen shows. As in the ViewModel, a message follows what is typed. */
    private var messages by mutableStateOf(emptyList<SupplierMessage>())

    private val aurora = SupplierMessage(UUID.randomUUID(), "Aurora", "(11) 90000-0000", "Olá!")
    private val boreal = SupplierMessage(UUID.randomUUID(), "Boreal", whatsapp = null, "Oi, Boreal!")

    @Test
    fun eachSupplierShowsItsNumberAndItsMessage() {
        show(aurora, boreal)

        for (text in listOf("Aurora", "(11) 90000-0000", "Olá!", "Boreal", "Oi, Boreal!")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onNodeWithText("Sem número de WhatsApp.", substring = true).assertIsDisplayed()
    }

    @Test
    fun theFieldAndTheButtonsActOnTheirSupplier() {
        show(aurora, boreal)

        compose.onNode(hasSetTextAction() and hasText("Oi, Boreal!")).performTextReplacement("Bom dia!")
        compose.onAllNodesWithText("Enviar no WhatsApp")[1].performClick()
        compose.onAllNodesWithText("Copiar mensagem")[1].performClick()
        compose.onAllNodesWithText("Enviar no WhatsApp")[0].performClick()
        compose.onAllNodesWithText("Copiar mensagem")[0].performClick()

        assertThat(events).containsExactly(
            boreal.supplierId to "Bom dia!",
            "send" to boreal.supplierId,
            "copy" to boreal.supplierId,
            "send" to aurora.supplierId,
            "copy" to aurora.supplierId,
        )
    }

    /** The button of a supplier that was opened stays, to send again. */
    @Test
    fun aSupplierAlreadyOpenedInWhatsAppSaysSo() {
        show(aurora, boreal)
        compose.onNodeWithText("Já aberto no WhatsApp").assertDoesNotExist()

        messages = listOf(aurora.copy(opened = true), boreal)

        compose.onAllNodesWithText("Já aberto no WhatsApp").assertCountEquals(1)
        compose.onAllNodesWithText("Enviar no WhatsApp")[0].assertIsEnabled()
    }

    @Test
    fun anOrderChangedAfterItWasOpenedSaysThatTheSupplierHasTheOlderOne() {
        show(aurora.copy(opened = true), boreal)
        compose.onNodeWithText("O pedido mudou", substring = true).assertDoesNotExist()

        messages = listOf(aurora.copy(opened = true, changed = true), boreal)

        compose.onNodeWithText("O pedido mudou depois disso. Envie de novo para o fornecedor ter a versão atual.").assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        compose.onNodeWithText("Já aberto no WhatsApp").assertIsDisplayed()
    }

    @Test
    fun aSupplierOpenedAndThenLeftWithoutAnOrderIsNamed() {
        show(boreal, withdrawn = listOf("Aurora"))

        compose.onNodeWithText("Aurora: já aberto no WhatsApp, mas agora sem nada no pedido. Avise o fornecedor.").assertIsDisplayed()
    }

    /** A change of the order can build the message again: the cursor may not stay in the middle of it. */
    @Test
    fun typingGoesOnAtTheEndOfAMessageThatWasBuiltAgain() {
        show(aurora)
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("Bom dia. ")
        messages = listOf(aurora.copy(text = "Olá! Segue o pedido."))

        field.performTextInput(" Até sexta!")

        assertThat(events.last()).isEqualTo(aurora.supplierId to "Olá! Segue o pedido. Até sexta!")
    }

    /** The other side of it: what is typed in the middle stays there. */
    @Test
    fun typingInTheMiddleOfTheMessageStaysThere() {
        show(aurora)
        val field = compose.onNode(hasSetTextAction())
        field.performTextInputSelection(TextRange(3))

        field.performTextInput(", Bia")
        field.performTextInput(" e Davi")

        assertThat(events.last()).isEqualTo(aurora.supplierId to "Olá, Bia e Davi!")
    }

    @Test
    fun aBlankMessageCanBeNeitherSentNorCopied() {
        show(aurora.copy(text = " "))

        compose.onNodeWithText("Enviar no WhatsApp").assertIsNotEnabled()
        compose.onNodeWithText("Copiar mensagem").assertIsNotEnabled()
    }

    /** The notice can appear without the field being touched, so a screen reader is told when it is on the screen. */
    @Test
    fun anOutdatedMessageSaysSoAndCanBeRebuilt() {
        show(aurora, boreal.copy(outdated = true))

        compose.onNodeWithText("Você editou a mensagem", substring = true).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        compose.onNodeWithText("Refazer a mensagem").performClick()

        assertThat(events).containsExactly("rebuild" to boreal.supplierId)
    }

    @Test
    fun aMessageUpToDateHasNothingToRebuild() {
        show(aurora)

        compose.onNodeWithText("Refazer a mensagem").assertDoesNotExist()
    }

    @Test
    fun aPhoneThatCannotOpenWhatsAppSaysWhatToDo() {
        show(aurora.copy(cannotOpen = true))

        compose.onNodeWithText("Não foi possível abrir o WhatsApp", substring = true).assertIsDisplayed()
    }

    /** What was typed can be deleted by another phone during the review. */
    @Test
    fun anOrderWithNothingLeftSaysSo() {
        show()

        compose.onNodeWithText("Não há mais nada para pedir.").assertIsDisplayed()
        compose.onNodeWithText("Enviar no WhatsApp").assertDoesNotExist()
    }

    /** A pull can take the last supplier out of the review, also one that was already opened. */
    @Test
    fun anOrderWithNothingLeftStillNamesWhoHasTheOlderOne() {
        show(withdrawn = listOf("Aurora"))

        compose.onNodeWithText("Não há mais nada para pedir.").assertIsDisplayed()
        compose.onNodeWithText("Aurora: já aberto", substring = true).assertIsDisplayed()
    }

    private fun show(vararg shown: SupplierMessage, withdrawn: List<String> = emptyList()) {
        messages = shown.toList()
        compose.setContent {
            BeverageInventoryTheme {
                OrderScreen(
                    OrderUiState(loaded = true, reviewing = true, messages = messages, withdrawn = withdrawn),
                    OrderActions(
                        onMessageChange = { supplier, text ->
                            events += supplier to text
                            messages = messages.map { if (it.supplierId == supplier) it.copy(text = text) else it }
                        },
                        onRebuildMessage = { events += "rebuild" to it },
                        onSend = { events += "send" to it },
                        onCopy = { events += "copy" to it },
                    ),
                )
            }
        }
    }
}
