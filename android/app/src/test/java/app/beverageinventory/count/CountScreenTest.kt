package app.beverageinventory.count

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.domain.PackageType
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isBetween
import assertk.assertions.isEqualTo
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The count of the whole stock: what each product shows and what can be typed. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h891dp")
class CountScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<Any>()
    private val juice = CountItem(UUID.randomUUID(), "Suco de uva", "Garrafa de 1 litro", PackageType.BUNDLE, unitsPerPackage = 6)
    private val soda = CountItem(UUID.randomUUID(), "Refrigerante", null, PackageType.CRATE, unitsPerPackage = 24)
    private val water = CountItem(UUID.randomUUID(), "Água com gás", null, PackageType.BOX, unitsPerPackage = 12)

    @Test
    fun aProductShowsItsLastCount() {
        show(juice.copy(lastCount = PreviousCount(7, "14/03/2026 12:00")))

        for (text in listOf(
            "Suco de uva",
            "Garrafa de 1 litro",
            "Última contagem: 7 un em 14/03/2026 12:00",
        )) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun aProductShowsItsSupplierBelowItsName() {
        show(juice.copy(supplier = "Distribuidora Aurora"), juice.copy(productId = UUID.randomUUID(), supplier = "Bebidas Boreal"))

        val names = compose.onAllNodesWithText("Suco de uva")
        names.assertCountEquals(2)
        listOf("Distribuidora Aurora", "Bebidas Boreal").forEachIndexed { index, supplier ->
            val name = names[index].getBoundsInRoot()
            val below = compose.onNodeWithText(supplier).assertIsDisplayed().getBoundsInRoot()
            assertThat(below.top.value).isBetween(name.bottom.value, name.bottom.value + 8)
        }
    }

    @Test
    fun aProductNeverCountedSaysSo() {
        show(juice)

        compose.onNodeWithText("Nunca contado").assertIsDisplayed()
    }

    @Test
    fun theButtonOfAPackageNamesItsType() {
        show(juice, water, soda)

        for (text in listOf("+1 fardo (6)", "+1 caixa (12)", "+1 engradado (24)")) {
            compose.onNodeWithText(text).assertIsDisplayed()
        }
    }

    /** One unit is typed, not added. */
    @Test
    fun aProductSoldByTheUnitHasNoButton() {
        show(CountItem(UUID.randomUUID(), "Vinho tinto", null, PackageType.UNIT, unitsPerPackage = 1))

        compose.onNode(field("Unidades")).assertIsDisplayed()
        compose.onNodeWithText("+1", substring = true).assertDoesNotExist()
    }

    @Test
    fun theSearchLeavesOnlyTheProductsWithThatName() {
        show(juice, water)

        compose.onNode(field("Buscar produto")).performTextInput("agua")

        compose.onNodeWithText("Água com gás").assertIsDisplayed()
        compose.onNodeWithText("Suco de uva").assertDoesNotExist()
        assertThat(events).containsExactly("search" to "agua")
    }

    @Test
    fun theSearchIsClearedWithOneTap() {
        show(state(juice, water).copy(search = "agua"))

        compose.onNodeWithContentDescription("Limpar busca").performClick()

        compose.onNodeWithText("Suco de uva").assertIsDisplayed()
        compose.onNodeWithContentDescription("Limpar busca").assertDoesNotExist()
    }

    /** What was typed for the others can still be saved. */
    @Test
    fun aSearchThatFindsNothingSaysSoAndKeepsTheButton() {
        show(state(juice.copy(units = "7"), water).copy(search = "vinho"))

        compose.onNodeWithText("Nenhum produto com esse nome.").assertIsDisplayed()
        compose.onNodeWithText("Finalizar contagem").assertIsEnabled()
    }

    /** The search stays in reach however far down the list is. */
    @Test
    fun theSearchStaysOnTheScreenAndItsResultStartsAtTheTop() {
        show(state(*Array(30) { juice.copy(productId = UUID.randomUUID(), name = if (it < 6) "Suco $it" else "Vinho $it") }))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Finalizar contagem"))

        compose.onNode(field("Buscar produto")).performTextInput("suco")

        compose.onNodeWithText("Suco 0").assertIsDisplayed()
    }

    @Test
    fun aRefusedProductFarUpTheListIsBroughtIntoView() {
        val items = Array(30) { juice.copy(productId = UUID.randomUUID(), name = "Suco $it", units = "7") }
        items[2] = items[2].copy(units = "1,5", refused = true)
        show(state(*items))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Finalizar contagem"))
        compose.onNodeWithText("Suco 2").assertDoesNotExist()

        compose.runOnIdle { current = current.copy(reveal = items[2].productId) }

        compose.onNodeWithText("Suco 2").assertIsDisplayed()
        assertThat(events).containsExactly("scrolled")
    }

    /** Otherwise the correction would go to the product typed last: "7" and then "15" would be 715 there. */
    @Test
    fun theKeyboardLeavesTheLastProductWhenAnotherIsRefused() {
        val refused = juice.copy(units = "1,5", refused = true)
        show(refused, water)
        val last = compose.onAllNodes(field("Unidades"))[1]
        last.performClick()
        last.assertIsFocused()

        compose.runOnIdle { current = current.copy(reveal = refused.productId) }

        last.assertIsNotFocused()
    }

    /** The first digits of the next count would go to the last product of the one that was saved. */
    @Test
    fun theNextCountStartsAtTheTopWithoutTheKeyboard() {
        show(state(*Array(30) { juice.copy(productId = UUID.randomUUID(), name = "Suco $it") }))
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Suco 29"))
        val last = compose.onAllNodes(field("Unidades")).onLast()
        last.performClick()

        compose.runOnIdle { current = current.copy(finalized = true, startOver = true) }

        compose.onNodeWithText("Suco 0").assertIsDisplayed()
        compose.onAllNodes(isFocused()).assertCountEquals(0)
        assertThat(events).containsExactly("scrolled")
    }

    /** The tab shows again with the notice of the last save still on it. */
    @Test
    fun theListStaysWhereItWasOnceTheNextCountStarted() {
        val shows = mutableStateOf(true)
        current = state(*Array(30) { juice.copy(productId = UUID.randomUUID(), name = "Suco $it") }).copy(finalized = true)
        compose.setContent {
            val holder = rememberSaveableStateHolder()
            if (shows.value) holder.SaveableStateProvider("count") { Shown() }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Suco 20"))

        compose.runOnIdle { shows.value = false }
        compose.runOnIdle { shows.value = true }

        compose.onNodeWithText("Suco 20").assertIsDisplayed()
    }

    @Test
    fun clearingTheSearchShowsTheListFromTheTop() {
        val items = Array(30) { juice.copy(productId = UUID.randomUUID(), name = if (it < 20) "Chá $it" else "Suco $it") }
        show(state(*items).copy(search = "suco"))

        compose.onNodeWithContentDescription("Limpar busca").performClick()

        compose.onNodeWithText("Chá 0").assertIsDisplayed()
    }

    /** The screen stays open, so it has to say that the count left it. */
    @Test
    fun aFinalizedCountIsTold() {
        show(state(juice).copy(finalized = true))

        compose.onNodeWithText("Contagem finalizada.").assertIsDisplayed()
    }

    @Test
    fun aDraftTellsWhenItStartedAndIsDiscardedFromThere() {
        show(state(juice.copy(units = "7")).copy(startedAt = "14/03/2026 12:00"))

        compose.onNodeWithText("Em andamento desde 14/03/2026 12:00").assertIsDisplayed()
        compose.onNodeWithText("Descartar").performClick()

        assertThat(events).containsExactly("ask")
    }

    @Test
    fun withoutADraftThereIsNothingToDiscard() {
        show(juice)

        // Told aloud too: it is what is left on the screen after a discard.
        compose.onNodeWithText("Nenhuma contagem em andamento.").assertIsDisplayed()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        compose.onNodeWithText("Descartar").assertDoesNotExist()
    }

    /** The list would jump under the finger that types. The native mode measures the text as a phone does. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theFirstValueDoesNotMoveTheList() {
        show(juice)
        val before = compose.onNodeWithText("Suco de uva").getBoundsInRoot().top

        compose.runOnIdle { current = current.copy(startedAt = "14/03/2026 12:00") }

        assertThat(compose.onNodeWithText("Suco de uva").getBoundsInRoot().top).isEqualTo(before)
    }

    @Test
    fun discardingIsConfirmedOrTakenBack() {
        show(state(juice.copy(units = "7")).copy(startedAt = "14/03/2026 12:00", discarding = true))

        compose.onNodeWithText("Descartar esta contagem?").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNode(hasText("Descartar") and hasAnyAncestor(isDialog())).performClick()

        assertThat(events).containsExactly("keep", "discard")
    }

    @Test
    fun theUnitsThePackageAndTheNoteBelongToTheirProduct() {
        show(juice, water.copy(note = ""))

        compose.onAllNodes(field("Unidades")).onFirst().performTextInput("7")
        compose.onNodeWithText("+1 caixa (12)").performClick()
        compose.onNodeWithText("Adicionar observação").performClick()
        compose.onNode(field("Observação")).performTextInput("1 trincada")

        assertThat(events).containsExactly(juice.productId to "7", water.productId, "note" to juice.productId, water.productId to "1 trincada")
    }

    /** Otherwise "9", one more package and "0" would be 105 and not 150: a wrong count, and nobody would notice. */
    @Test
    fun typingGoesOnAfterTheUnitsOfAPackage() {
        show(juice, water)
        val field = compose.onAllNodes(field("Unidades")).onFirst()
        field.performTextInput("9")
        compose.onNodeWithText("+1 fardo (6)").performClick()

        field.performTextInput("0")

        assertThat(events.last()).isEqualTo(juice.productId to "150")
    }

    /** The staff types one product after the other without leaving the keyboard. */
    @Test
    fun theKeyboardGoesFromTheUnitsOfOneProductToTheNext() {
        show(juice, water)
        val fields = compose.onAllNodes(field("Unidades"))
        fields[0].performClick()

        fields[0].performImeAction()

        fields[1].assertIsFocused()
    }

    @Test
    fun unitsThatCannotBeReadAreToldAtTheFieldAndAtTheButton() {
        show(juice.copy(units = "1,5", refused = true), water)

        compose.onNodeWithText("Digite um número inteiro a partir de 0.").assertIsDisplayed()
        compose.onNodeWithText("Confira as unidades", substring = true).assertIsDisplayed()
    }

    @Test
    fun aCountIsFinalizedOnceSomethingIsTyped() {
        show(juice.copy(units = "7"))

        compose.onNodeWithText("Finalizar contagem").assertIsEnabled().performClick()

        assertThat(events).containsExactly("finalize")
    }

    @Test
    fun nothingTypedCannotBeFinalized() {
        show(juice)

        compose.onNodeWithText("Finalizar contagem").assertIsNotEnabled()
    }

    @Test
    fun anIncompleteCountIsConfirmedOrTakenBack() {
        show(state(juice.copy(units = "7"), water).copy(leftOut = 1))

        compose.onNodeWithText("Finalizar contagem incompleta?").assertIsDisplayed()
        compose.onNodeWithText("1 produto está sem quantidade.", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("Finalizar").performClick()

        assertThat(events).containsExactly("dismiss", "confirm")
    }

    @Test
    fun aStockWithoutProductsHasNothingToSearchOrToSave() {
        show(state())

        compose.onNodeWithText("Nenhum produto ainda.", substring = true).assertIsDisplayed()
        compose.onNode(field("Buscar produto")).assertDoesNotExist()
        compose.onNodeWithText("Finalizar contagem").assertDoesNotExist()
    }

    /** It would flash on every opening of the screen. */
    @Test
    fun aCountThatIsStillBeingReadDoesNotSayThatItIsEmpty() {
        show(CountUiState())

        compose.onNodeWithText("Nenhum produto ainda.", substring = true).assertDoesNotExist()
    }

    @Test
    fun theButtonIsBelowTheLastProductOfALongList() {
        show(state(*Array(30) { juice.copy(productId = UUID.randomUUID(), name = "Suco $it", units = "7") }))

        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Finalizar contagem"))

        compose.onNodeWithText("Suco 29").assertIsDisplayed()
        compose.onNodeWithText("Finalizar contagem").assertIsDisplayed()
        assertThat(compose.onAllNodesWithText("Suco 0").fetchSemanticsNodes()).containsExactly()
    }

    private var current by mutableStateOf(CountUiState())

    private fun field(label: String) = hasSetTextAction() and hasText(label)

    private fun state(vararg items: CountItem) = CountUiState(loaded = true, items = items.toList())

    private fun show(vararg items: CountItem) = show(state(*items))

    /** The units follow what is typed, as with the ViewModel: a field whose value does not follow tells its old one again. */
    private fun show(state: CountUiState) {
        current = state
        compose.setContent { Shown() }
    }

    @Composable
    private fun Shown() {
        BeverageInventoryTheme {
            CountScreen(
                current,
                CountActions(
                    onUnitsChange = { id, units ->
                        events += id to units
                        current = current.copy(items = current.items.map { if (it.productId == id) it.copy(units = units) else it })
                    },
                    onAddPackage = { id ->
                        events += id
                        current = current.copy(
                            items = current.items.map {
                                if (it.productId == id) it.copy(units = "${(it.units.toIntOrNull() ?: 0) + it.unitsPerPackage}") else it
                            },
                        )
                    },
                    onAddNote = { events += "note" to it },
                    onNoteChange = { id, note -> events += id to note },
                    onSearchChange = {
                        events += "search" to it
                        current = current.copy(search = it)
                    },
                    onScrolled = {
                        events += "scrolled"
                        current = current.copy(reveal = null, startOver = false)
                    },
                    onFinalize = { events += "finalize" },
                    onConfirmIncomplete = { events += "confirm" },
                    onDismissIncomplete = { events += "dismiss" },
                    onAskDiscard = { events += "ask" },
                    onDiscard = { events += "discard" },
                    onKeepDraft = { events += "keep" },
                ),
            )
        }
    }
}
