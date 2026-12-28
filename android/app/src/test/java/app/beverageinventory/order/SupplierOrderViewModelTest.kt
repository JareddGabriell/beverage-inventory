package app.beverageinventory.order

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.domain.WhatsAppLink
import app.beverageinventory.supplier.CatalogOnThisPhone
import app.beverageinventory.testing.MainDispatcherRule
import app.beverageinventory.testing.MovableClock
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.Duration
import java.time.Instant
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The review of one supplier's order, on the real local data and with the texts of strings.xml (#67). */
@RunWith(AndroidJUnit4::class)
class SupplierOrderViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val supplier = aSupplier(name = "Aurora").copy(whatsapp = "5511900000000")

    /** Each with 6 units per package, minimum 10 and target 24: 3 and 4 packages with the counts below. */
    private val juice = aProduct(supplier.id, name = "Suco de uva")
    private val water = aProduct(supplier.id, name = "Água com gás")

    @Before
    fun storeALowCount() = runBlocking {
        phone.database.supplierDao().upsert(supplier)
        listOf(juice, water).forEach { phone.database.productDao().upsert(it) }
        count(juice to 7, water to 0)
    }

    @Test
    fun theOrderShowsItsProductsAndTheApprovedMessage() = runTest {
        val state = order().loaded()

        assertThat(state.supplierName to state.whatsapp).isEqualTo("Aurora" to "(11) 90000-0000")
        assertThat(state.lines).containsExactly(
            OrderLine(water.id, "Água com gás", countedUnits = 0, target = 24, unitsPerPackage = 6, packages = 4),
            OrderLine(juice.id, "Suco de uva", countedUnits = 7, target = 24, unitsPerPackage = 6, packages = 3),
        )
        assertThat(state.message).isEqualTo(message("• Água com gás: 24 un", "• Suco de uva: 18 un"))
        assertThat(state.canSend).isTrue()
        assertThat(state.outdated to state.gone).isEqualTo(false to false)
    }

    @Test
    fun anAdjustmentChangesTheLineAndTheMessage() = runTest {
        val order = order()
        order.loaded()

        order.uiState.test {
            awaitItem()

            order.onAddPackage(juice.id)
            val more = awaitItem()
            assertThat(more.lines.map { it.packages to it.units }).containsExactly(4 to 24L, 4 to 24L)
            assertThat(more.message).isEqualTo(message("• Água com gás: 24 un", "• Suco de uva: 24 un"))

            order.onRemovePackage(water.id)
            val less = awaitItem()
            assertThat(less.lines.map { it.packages }).containsExactly(3, 4)
            assertThat(less.message).isEqualTo(message("• Água com gás: 18 un", "• Suco de uva: 24 un"))
        }
    }

    @Test
    fun aProductTakenDownToZeroLeavesTheMessageAndCanComeBack() = runTest {
        val order = order()
        order.loaded()

        repeat(5) { order.onRemovePackage(water.id) }

        val state = order.uiState.value
        assertThat(state.lines.map { it.packages }).containsExactly(0, 3)
        assertThat(state.message).isEqualTo(message("• Suco de uva: 18 un"))

        order.onAddPackage(water.id)
        assertThat(order.uiState.value.message).isEqualTo(message("• Água com gás: 6 un", "• Suco de uva: 18 un"))
    }

    @Test
    fun anAdjustmentIsNotSaved() = runTest {
        val first = order()
        first.loaded()
        first.onAddPackage(juice.id)

        val again = order().loaded()

        assertThat(again.lines.map { it.packages }).containsExactly(4, 3)
        assertThat(phone.database.outboxDao().pending()).isEmpty()
    }

    /** What the manager typed is never lost to an adjustment: the screen says that the two differ. */
    @Test
    fun anEditedMessageStaysAndIsOutdatedOnceAQuantityChanges() = runTest {
        val order = order()
        order.loaded()
        order.onMessageChange("Bom dia! Só 18 sucos.")
        assertThat(order.uiState.value.message).isEqualTo("Bom dia! Só 18 sucos.")
        assertThat(order.uiState.value.outdated).isFalse()

        order.onAddPackage(juice.id)

        assertThat(order.uiState.value.message).isEqualTo("Bom dia! Só 18 sucos.")
        assertThat(order.uiState.value.outdated).isTrue()
        order.onMessageChange("Bom dia! Só 18 sucos, por favor.")
        assertThat(order.uiState.value.outdated).isTrue()
    }

    @Test
    fun anAdjustmentThatIsUndoneLeavesTheEditedMessageUpToDate() = runTest {
        val order = order()
        order.loaded()
        order.onMessageChange("Bom dia!")
        order.onAddPackage(juice.id)

        order.onRemovePackage(juice.id)

        assertThat(order.uiState.value.message to order.uiState.value.outdated).isEqualTo("Bom dia!" to false)
    }

    @Test
    fun rebuildingTheMessageFollowsTheQuantitiesAgain() = runTest {
        val order = order()
        order.loaded()
        order.onMessageChange("Bom dia!")
        order.onAddPackage(juice.id)

        order.onRebuildMessage()

        assertThat(order.uiState.value.message).isEqualTo(message("• Água com gás: 24 un", "• Suco de uva: 24 un"))
        assertThat(order.uiState.value.outdated).isFalse()
        order.onAddPackage(juice.id)
        assertThat(order.uiState.value.message).isEqualTo(message("• Água com gás: 24 un", "• Suco de uva: 30 un"))
    }

    /** Typing a letter and deleting it is no edit. */
    @Test
    fun anEditThatIsUndoneFollowsTheQuantitiesAgain() = runTest {
        val order = order()
        val built = order.loaded().message
        order.onMessageChange("$built ")
        order.onMessageChange(built)

        order.onAddPackage(juice.id)

        assertThat(order.uiState.value.message).isEqualTo(message("• Água com gás: 24 un", "• Suco de uva: 24 un"))
    }

    @Test
    fun sendingOpensWhatsAppWithTheNumberAndTheTextAsEdited() = runTest {
        val order = order()
        order.loaded()
        order.onMessageChange("Bom dia & obrigado!")

        order.effects.test {
            order.onSend()

            assertThat(awaitItem())
                .isEqualTo(OrderEffect.OpenWhatsApp("https://wa.me/5511900000000?text=Bom%20dia%20%26%20obrigado%21"))
            expectNoEvents()
        }
    }

    @Test
    fun aSupplierWithoutANumberIsSentWithoutOne() = runTest {
        phone.database.supplierDao().upsert(supplier.copy(whatsapp = null))
        val order = order()
        val state = order.loaded()
        assertThat(state.whatsapp).isNull()

        order.effects.test {
            order.onSend()

            assertThat(awaitItem()).isEqualTo(OrderEffect.OpenWhatsApp(WhatsAppLink.of(number = null, state.message)))
        }
    }

    @Test
    fun copyingGivesTheMessageAsItShows() = runTest {
        val order = order()
        order.loaded()
        order.onAddPackage(juice.id)

        order.effects.test {
            order.onCopy()
            assertThat(awaitItem())
                .isEqualTo(OrderEffect.Copy(message("• Água com gás: 24 un", "• Suco de uva: 24 un")))

            order.onMessageChange("Bom dia!")
            order.onCopy()
            assertThat(awaitItem()).isEqualTo(OrderEffect.Copy("Bom dia!"))
        }
    }

    @Test
    fun anOrderOfNothingOrABlankMessageIsNeitherSentNorCopied() = runTest {
        val order = order()
        order.loaded()

        order.effects.test {
            order.onMessageChange("  ")
            assertThat(order.uiState.value.canSend).isFalse()
            order.onSend()
            order.onCopy()

            order.onRebuildMessage()
            repeat(4) { order.onRemovePackage(water.id) }
            repeat(3) { order.onRemovePackage(juice.id) }
            assertThat(order.uiState.value.canSend).isFalse()
            order.onSend()
            order.onCopy()

            expectNoEvents()
        }
    }

    @Test
    fun aPhoneThatCannotOpenTheLinkSaysSoUntilTheNextAttempt() = runTest {
        val order = order()
        order.loaded()

        order.onCannotOpen()
        assertThat(order.uiState.value.cannotOpen).isTrue()

        order.onSend()
        assertThat(order.uiState.value.cannotOpen).isFalse()
    }

    /** Another phone can count while the manager reviews. What the manager chose stays. */
    @Test
    fun aNewCountChangesTheSuggestionButNotAnAdjustment() = runTest {
        val order = order()
        order.loaded()
        order.onAddPackage(juice.id)

        count(juice to 0, water to 10, at = SessionFakes.NOW.plusSeconds(60))

        val state = order.uiState.first { state -> state.lines.map { it.countedUnits } == listOf(10, 0) }
        assertThat(state.lines.map { it.packages }).containsExactly(3, 4)
        assertThat(state.message).isEqualTo(message("• Água com gás: 18 un", "• Suco de uva: 24 un"))
    }

    @Test
    fun theOrderEndsWhenTheStockIsBack() = runTest {
        val order = order()
        order.loaded()

        count(juice to 24, water to 24, at = SessionFakes.NOW.plusSeconds(60))

        assertThat(order.uiState.first { it.gone }.canSend).isFalse()
    }

    @Test
    fun theOrderEndsWhenTheSupplierIsDeleted() = runTest {
        val order = order()
        order.loaded()

        phone.database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW))

        assertThat(order.uiState.first { it.gone }.lines).isEmpty()
    }

    /** An order left open past midnight goes with the date of the day it is sent. */
    @Test
    fun theMessageIsDatedWhenItIsSentOrCopied() = runTest {
        val clock = MovableClock(SessionFakes.NOW)
        val order = order(clock = clock)
        order.loaded()
        val items = arrayOf("• Água com gás: 24 un", "• Suco de uva: 18 un")

        order.effects.test {
            clock.advance(Duration.ofDays(1))
            order.onCopy()
            assertThat(awaitItem()).isEqualTo(OrderEffect.Copy(message(*items, date = "15/03/2026")))

            clock.advance(Duration.ofDays(1))
            order.onSend()
            assertThat(awaitItem()).isEqualTo(
                OrderEffect.OpenWhatsApp(WhatsAppLink.of(supplier.whatsapp, message(*items, date = "16/03/2026"))),
            )
        }
    }

    /** The notice is about the quantities, and a new day changes none. */
    @Test
    fun aNewDayDoesNotMakeAnEditedMessageOutdated() = runTest {
        val clock = MovableClock(SessionFakes.NOW)
        val order = order(clock = clock)
        order.loaded()
        order.onMessageChange("Bom dia!")
        clock.advance(Duration.ofDays(1))

        order.onAddPackage(juice.id)
        order.onRemovePackage(juice.id)

        assertThat(order.uiState.value.message to order.uiState.value.outdated).isEqualTo("Bom dia!" to false)
    }

    /** Android can end the process while the manager is in WhatsApp, and then restores the screen. */
    @Test
    fun theReviewSurvivesTheEndOfTheProcess() = runTest {
        val saved = SavedStateHandle()
        val before = order(saved)
        before.loaded()
        before.onMessageChange("Bom dia!")
        before.onAddPackage(juice.id)

        // What Android keeps is a copy, not the handle itself.
        val after = order(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }))
        val state = after.loaded()

        assertThat(state.lines.map { it.packages }).containsExactly(4, 4)
        assertThat(state.message to state.outdated).isEqualTo("Bom dia!" to true)
    }

    /** The names, the number and the text may not reach a log line (security.md). */
    @Test
    fun theTextsStayOutOfToString() = runTest {
        val order = order()
        val state = order.loaded()
        val texts = listOf(state, state.lines, OrderEffect.Copy("Obrigado"), OrderEffect.OpenWhatsApp("https://wa.me/5511?text=Obrigado"))
            .joinToString()

        assertThat(listOf("Aurora", "90000", "Suco", "Obrigado", "wa.me").any { it in texts }).isFalse()
    }

    private fun message(vararg items: String, date: String = "14/03/2026"): String =
        (listOf("Olá! Segue o pedido de bebidas do restaurante ($date):") + items + "Obrigado!").joinToString("\n")

    private fun order(
        saved: SavedStateHandle = SavedStateHandle(),
        clock: Clock = SessionFakes.clock,
    ) = SupplierOrderViewModel(
        supplier.id,
        OrderRepository(phone.database),
        OrderMessageModule.orderMessage(ApplicationProvider.getApplicationContext<Context>(), clock),
        saved,
    )

    /** Room answers on its own threads, so this waits on the real clock and not on the virtual one of runTest. */
    private suspend fun SupplierOrderViewModel.loaded(): SupplierOrderUiState = withContext(Dispatchers.Default) {
        checkNotNull(withTimeoutOrNull(10.seconds) { uiState.first { it.supplierName != null } }) { "The order was not read" }
    }

    private suspend fun count(vararg units: Pair<ProductEntity, Int>, at: Instant = SessionFakes.NOW) {
        val count = aCount(countedAt = at)
        phone.database.countDao()
            .insertIfAbsent(count, units.map { (product, quantity) -> anItem(count.id, product.id, quantity) })
    }
}
