package app.beverageinventory.order

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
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

/** The review of an order: what it shows, and what each button does (#67). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h1200dp")
class SupplierOrderScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()

    /** What the screen shows. As in the ViewModel, the message follows what is typed. */
    private var state by mutableStateOf(SupplierOrderUiState())

    private val juice = OrderLine(UUID.randomUUID(), "Suco de uva", countedUnits = 7, target = 24, unitsPerPackage = 6, packages = 3)
    private val water = OrderLine(UUID.randomUUID(), "Água com gás", countedUnits = 0, target = 12, unitsPerPackage = 12, packages = 1)
    private val order = SupplierOrderUiState("Aurora", "(11) 90000-0000", listOf(water, juice), message = "Olá!")

    @Test
    fun theOrderShowsTheSupplierAndEachProductInPackagesAndUnits() {
        show(order)

        for (text in listOf(
            "Aurora",
            "(11) 90000-0000",
            "Água com gás",
            "Contado: 0 un · Ideal: 12 un",
            "1 conjunto de 12",
            "12 un",
            "Suco de uva",
            "Contado: 7 un · Ideal: 24 un",
            "3 conjuntos de 6",
            "18 un",
        )) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun theButtonsOfAProductAdjustItsPackages() {
        show(order)

        compose.onNodeWithContentDescription("Mais um conjunto de Suco de uva").performClick()
        compose.onNodeWithContentDescription("Menos um conjunto de Água com gás").performClick()

        assertThat(events).containsExactly("add" to juice.productId, "remove" to water.productId)
    }

    @Test
    fun aProductWithoutPackagesIsLeftOutAndCannotGoLower() {
        show(order.copy(lines = listOf(juice.copy(packages = 0))))

        compose.onNodeWithText("Fora do pedido").assertIsDisplayed()
        compose.onNodeWithContentDescription("Menos um conjunto de Suco de uva").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Mais um conjunto de Suco de uva").assertIsEnabled()
    }

    @Test
    fun theMessageCanBeEditedSentAndCopied() {
        show(order)

        compose.onNode(hasSetTextAction() and hasText("Olá!")).performTextReplacement("Bom dia!")
        compose.onNodeWithText("Enviar no WhatsApp").performClick()
        compose.onNodeWithText("Copiar mensagem").performClick()

        assertThat(events).containsExactly("Bom dia!", "send", "copy")
    }

    /** A button or a new count can build the message again: the cursor may not stay in the middle of it. */
    @Test
    fun typingGoesOnAtTheEndOfAMessageThatWasBuiltAgain() {
        show(order)
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("Bom dia. ")
        state = order.copy(message = "Olá! Segue o pedido.")

        field.performTextInput(" Até sexta!")

        assertThat(events.last()).isEqualTo("Olá! Segue o pedido. Até sexta!")
    }

    /** The other side of it: what is typed in the middle stays there. */
    @Test
    fun typingInTheMiddleOfTheMessageStaysThere() {
        show(order.copy(message = "Olá!"))
        val field = compose.onNode(hasSetTextAction())
        field.performTextInputSelection(TextRange(3))

        field.performTextInput(", Bia")
        field.performTextInput(" e Davi")

        assertThat(events.last()).isEqualTo("Olá, Bia e Davi!")
    }

    @Test
    fun anOrderOfNothingCanBeNeitherSentNorCopied() {
        show(order.copy(lines = listOf(juice.copy(packages = 0))))

        compose.onNodeWithText("Enviar no WhatsApp").assertIsNotEnabled()
        compose.onNodeWithText("Copiar mensagem").assertIsNotEnabled()
    }

    /** The notice appears without the field being touched, so a screen reader is told when it is on the screen. */
    @Test
    fun anOutdatedMessageSaysSoAndCanBeRebuilt() {
        show(order.copy(outdated = true))

        compose.onNodeWithText("Você editou a mensagem", substring = true).assertIsDisplayed()
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        compose.onNodeWithText("Refazer a mensagem").performClick()

        assertThat(events).containsExactly("rebuild")
    }

    @Test
    fun aMessageUpToDateHasNothingToRebuild() {
        show(order)

        compose.onNodeWithText("Refazer a mensagem").assertDoesNotExist()
    }

    @Test
    fun aSupplierWithoutANumberSaysThatTheContactIsPickedInWhatsApp() {
        show(order.copy(whatsapp = null))

        compose.onNodeWithText("Sem número de WhatsApp.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Enviar no WhatsApp").assertIsEnabled()
    }

    @Test
    fun aPhoneThatCannotOpenWhatsAppSaysWhatToDo() {
        show(order.copy(cannotOpen = true))

        compose.onNodeWithText("Não foi possível abrir o WhatsApp", substring = true).assertIsDisplayed()
    }

    @Test
    fun anOrderThatEndedSaysSoAndHasNothingToSend() {
        show(SupplierOrderUiState(gone = true))

        compose.onNodeWithText("Não há mais nada para pedir a este fornecedor.").assertIsDisplayed()
        compose.onNodeWithText("Enviar no WhatsApp").assertDoesNotExist()
    }

    /** It would flash on every opening of the screen. */
    @Test
    fun anOrderStillBeingReadShowsNothing() {
        show(SupplierOrderUiState())

        compose.onNodeWithText("Enviar no WhatsApp").assertDoesNotExist()
        compose.onNodeWithText("Não há mais nada", substring = true).assertDoesNotExist()
    }

    private fun show(shown: SupplierOrderUiState) {
        state = shown
        compose.setContent {
            BeverageInventoryTheme {
                SupplierOrderScreen(
                    state,
                    SupplierOrderActions(
                        onAddPackage = { events += "add" to it },
                        onRemovePackage = { events += "remove" to it },
                        onMessageChange = {
                            events += it
                            state = state.copy(message = it)
                        },
                        onRebuildMessage = { events += "rebuild" },
                        onSend = { events += "send" },
                        onCopy = { events += "copy" },
                    ),
                )
            }
        }
    }
}
