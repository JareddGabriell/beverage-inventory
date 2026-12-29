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
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.input.ImeAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.PackageType
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The first step of an order: what was counted, and the packages to order (#121). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h1200dp")
class OrderScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()

    /** What the screen shows. As in the ViewModel, a field follows what is typed. */
    private var state by mutableStateOf(OrderUiState())

    private val water = line("Água com gás", PackageType.BOX, units = 12, counted = 0)
    private val juice = line("Suco de uva", PackageType.BUNDLE, units = 6, counted = 7)
    private val beer = line("Cerveja", PackageType.CRATE, units = 24, counted = 48)
    private val wine = line("Vinho", PackageType.UNIT, units = 1, counted = 3)

    @Test
    fun eachProductShowsWhatWasCountedAndAFieldNamedAfterItsPackage() {
        show(water, juice, beer, wine)

        for (text in listOf(
            "Água com gás",
            "Contado: 0 un · Caixa com 12",
            "Suco de uva",
            "Contado: 7 un · Fardo com 6",
            "Cerveja",
            "Contado: 48 un · Engradado com 24",
            "Vinho",
            "Contado: 3 un · Unidade",
        )) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onAllNodesWithText("Aurora").assertCountEquals(4)
        for (label in listOf("Caixas", "Fardos", "Engradados", "Unidades")) {
            compose.onNode(hasSetTextAction() and hasText(label)).assertIsDisplayed()
        }
    }

    @Test
    fun whatIsTypedGoesToItsProduct() {
        show(water, juice)

        val field = compose.onNode(hasSetTextAction() and hasText("Fardos"))
        field.performTextInput("1")
        field.performTextInput("2")

        assertThat(events).containsExactly(juice.productId to "1", juice.productId to "12")
    }

    /** The key of the keyboard goes to the next product that has a field, and ends at the last one. */
    @Test
    fun theKeyboardGoesFromAProductToTheNext() {
        show(water, juice, wine.copy(supplier = null, obstacle = OrderObstacle.SupplierDeleted))

        compose.onNode(hasSetTextAction() and hasText("Caixas")).assert(hasImeAction(ImeAction.Next))
        compose.onNode(hasSetTextAction() and hasText("Fardos")).assert(hasImeAction(ImeAction.Done))
    }

    @Test
    fun whatCannotBeOrderedSaysWhyAndHasNoField() {
        show(
            water.copy(obstacle = OrderObstacle.ProductDeleted),
            juice.copy(supplier = null, obstacle = OrderObstacle.SupplierDeleted),
            OrderLine(UUID.randomUUID(), name = null, supplier = null, soldAs = null, countedUnits = 9, obstacle = OrderObstacle.ProductUnknown),
            wine.copy(supplier = null, obstacle = OrderObstacle.SupplierUnknown),
        )

        for (text in listOf(
            "Água com gás",
            "Excluído desde a contagem. Não pode ser pedido.",
            "Suco de uva",
            "O fornecedor foi excluído desde a contagem. Não pode ser pedido.",
            "Produto desconhecido",
            "Contado: 9 un",
            "Este aparelho não tem mais este produto. Não pode ser pedido.",
            "O fornecedor ainda não chegou a este aparelho. Sincronize para poder pedir.",
        )) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
        compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        compose.onNodeWithText("Revisar pedido").assertIsNotEnabled()
    }

    @Test
    fun theReviewOpensOnceSomethingIsOrdered() {
        show(water, juice)
        compose.onNodeWithText("Revisar pedido").assertIsNotEnabled()

        compose.onNode(hasSetTextAction() and hasText("Caixas")).performTextInput("2")
        compose.onNodeWithText("Revisar pedido").assertIsEnabled().performClick()

        assertThat(events).containsExactly(water.productId to "2", "review")
    }

    /** The refusal comes from the button, so a screen reader is told. */
    @Test
    fun aRefusedNumberSaysSoInItsFieldAndAtTheButton() {
        show(water, juice.copy(packages = "1,5", refused = true))

        for (text in listOf("Digite um número inteiro a partir de 0.", "Confira os números: há um produto com um número inválido.")) {
            compose.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion))
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h600dp")
    fun aRefusedProductComesIntoViewAndTheKeyboardLeavesTheOther() {
        val lines = List(12) { line("Suco $it", PackageType.BUNDLE, units = 6, counted = 7).copy(packages = "1") }
        show(*lines.toTypedArray())
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Revisar pedido"))
        compose.onNode(hasSetTextAction() and hasText("1") and SemanticsMatcher("last") { it.config[SemanticsProperties.ImeAction] == ImeAction.Done })
            .performClick()

        state = state.copy(reveal = lines[2].productId)

        compose.onNodeWithText("Suco 2").assertIsDisplayed()
        compose.onNode(isFocused()).assertDoesNotExist()
        assertThat(events).containsExactly("scrolled")
    }

    /** Without packages there is no review, which would say it. */
    @Test
    fun aSupplierOpenedAndThenLeftWithoutAnOrderIsNamedWhenNothingIsOrdered() {
        show(water, juice)
        state = state.copy(withdrawn = listOf("Aurora"))
        compose.onNodeWithText("Aurora: já aberto", substring = true).assertIsDisplayed()

        state = state.copy(lines = listOf(water.copy(packages = "1"), juice))

        compose.onNodeWithText("Aurora: já aberto", substring = true).assertDoesNotExist()
    }

    @Test
    fun leavingAsksWhetherToDiscardTheOrder() {
        show(water.copy(packages = "1"))
        compose.onNodeWithText("Descartar este pedido?").assertDoesNotExist()

        state = state.copy(leaving = true)

        compose.onNodeWithText("Descartar este pedido?").assertIsDisplayed()
        compose.onNodeWithText("Ele não fica guardado no app. O que você digitou será perdido.").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Descartar").performClick()
        assertThat(events).containsExactly("stay", "discard")
    }

    /** It would flash on every opening of the screen. */
    @Test
    fun aCountStillBeingReadShowsNothing() {
        state = OrderUiState()
        setContent()

        compose.onNodeWithText("Revisar pedido").assertDoesNotExist()
    }

    private fun hasImeAction(action: ImeAction) = SemanticsMatcher.expectValue(SemanticsProperties.ImeAction, action)

    private fun line(name: String, type: PackageType, units: Int, counted: Int) =
        OrderLine(UUID.randomUUID(), name, "Aurora", SoldAs(type, units), counted)

    private fun show(vararg lines: OrderLine) {
        state = OrderUiState(loaded = true, lines = lines.toList())
        setContent()
    }

    private fun setContent() = compose.setContent {
        BeverageInventoryTheme {
            OrderScreen(
                state,
                OrderActions(
                    onPackagesChange = { product, typed ->
                        events += product to typed
                        state = state.copy(lines = state.lines.map { if (it.productId == product) it.copy(packages = typed) else it })
                    },
                    onReview = { events += "review" },
                    onDiscard = { events += "discard" },
                    onStay = { events += "stay" },
                    onScrolled = {
                        events += "scrolled"
                        state = state.copy(reveal = null)
                    },
                ),
            )
        }
    }
}
