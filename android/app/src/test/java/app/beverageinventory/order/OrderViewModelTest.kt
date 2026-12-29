package app.beverageinventory.order

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.domain.PackageType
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
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The order from a count, on the real local data and with the texts of strings.xml (#121). */
@RunWith(AndroidJUnit4::class)
class OrderViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val aurora = aSupplier(name = "Aurora").copy(whatsapp = "5511900000000")
    private val boreal = aSupplier(name = "Boreal").copy(whatsapp = null)

    /** Bundles of 6 units. */
    private val juice = aProduct(aurora.id, name = "Suco de uva")
    private val water = aProduct(aurora.id, name = "Água com gás").copy(packageType = PackageType.BOX, unitsPerPackage = 12)
    private val wine = aProduct(boreal.id, name = "Vinho").copy(packageType = PackageType.UNIT, unitsPerPackage = 1)

    private val count = aCount()

    private val opened = mutableListOf<OrderViewModel>()

    /** LANDMINE: see CountViewModelTest: a ViewModel left open races with the reset of Dispatchers.Main. */
    @After
    fun closeTheOrders() = runBlocking { opened.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }

    @Before
    fun storeACount() = runBlocking {
        listOf(aurora, boreal).forEach { phone.database.supplierDao().upsert(it) }
        listOf(juice, water, wine).forEach { phone.database.productDao().upsert(it) }
        val items = listOf(wine to 3, juice to 7, water to 0).map { (product, units) -> anItem(count.id, product.id, units) }
        phone.database.countDao().insertIfAbsent(count, items)
    }

    @Test
    fun everyProductOfTheCountIsThereByNameAndNothingIsSuggested() = runTest {
        val state = order().loaded()

        assertThat(state.lines).containsExactly(
            OrderLine(water.id, "Água com gás", "Aurora", SoldAs(PackageType.BOX, 12), countedUnits = 0),
            OrderLine(juice.id, "Suco de uva", "Aurora", SoldAs(PackageType.BUNDLE, 6), countedUnits = 7),
            OrderLine(wine.id, "Vinho", "Boreal", SoldAs(PackageType.UNIT, 1), countedUnits = 3),
        )
        assertThat(state.lines.map { it.packages }).containsExactly("", "", "")
        assertThat(state.canReview to state.reviewing).isEqualTo(false to false)
    }

    @Test
    fun theTypedPackagesShowAtOnceAndAllowTheReview() = runTest {
        val order = order()
        order.loaded()

        order.uiState.test {
            awaitItem()

            order.onPackagesChange(juice.id, "2")
            val typed = awaitItem()
            assertThat(typed.lines.map { it.packages }).containsExactly("", "2", "")
            assertThat(typed.canReview).isTrue()

            order.onPackagesChange(juice.id, "")
            assertThat(awaitItem().canReview).isFalse()
        }
    }

    @Test
    fun theReviewHasOneMessageForEachSupplier() = runTest {
        val order = order()
        order.loaded()
        type(order, wine.id to "5", juice.id to "2", water.id to "1")

        order.onReview()

        val state = order.uiState.value
        assertThat(state.reviewing).isTrue()
        assertThat(state.messages).containsExactly(
            SupplierMessage(
                aurora.id,
                "Aurora",
                "(11) 90000-0000",
                message("• Água com gás: 1 caixa (12 un)", "• Suco de uva: 2 fardos (12 un)"),
            ),
            SupplierMessage(boreal.id, "Boreal", whatsapp = null, message("• Vinho: 5 un")),
        )
    }

    @Test
    fun anEmptyFieldOrZeroLeavesTheProductOut() = runTest {
        val order = order()
        order.loaded()
        type(order, juice.id to "3", water.id to "0")

        order.onReview()

        assertThat(order.uiState.value.messages.map { it.text }).containsExactly(message("• Suco de uva: 3 fardos (18 un)"))
    }

    @Test
    fun anOrderOfNothingHasNoReview() = runTest {
        val order = order()
        order.loaded()
        order.onReview()
        assertThat(order.uiState.value.reviewing).isFalse()

        type(order, juice.id to "0", water.id to "  ")
        order.onReview()

        assertThat(order.uiState.value.canReview to order.uiState.value.reviewing).isEqualTo(false to false)
    }

    /** "1,5" is never read as 15, and never left out in silence. */
    @Test
    fun aNumberThatCannotBeReadIsRefusedAndBroughtIntoView() = runTest {
        val order = order()
        order.loaded()
        type(order, water.id to "2", juice.id to "1,5", wine.id to "-1")

        order.onReview()

        val refused = order.uiState.value
        assertThat(refused.reviewing).isFalse()
        assertThat(refused.lines.map { it.refused }).containsExactly(false, true, true)
        assertThat(refused.reveal).isEqualTo(juice.id)

        order.onScrolled()
        order.onPackagesChange(juice.id, "1")
        assertThat(order.uiState.value.reveal).isNull()
        assertThat(order.uiState.value.lines.map { it.refused }).containsExactly(false, false, true)
        order.onPackagesChange(wine.id, "1")
        order.onReview()
        assertThat(order.uiState.value.reviewing).isTrue()
    }

    @Test
    fun whatWasDeletedOrIsNotOnThisPhoneCannotBeOrderedAndSaysWhy() = runTest {
        val unknown = UUID.randomUUID()
        val older = aCount()
        val counted = listOf(water.id, juice.id, wine.id, unknown).map { anItem(older.id, it, quantity = 1) }
        phone.database.countDao().insertIfAbsent(older, counted)
        phone.database.productDao().upsert(water.copy(deletedAt = SessionFakes.NOW))
        phone.database.supplierDao().upsert(boreal.copy(deletedAt = SessionFakes.NOW))
        val order = order(countId = older.id)
        order.loaded()

        type(order, water.id to "1", wine.id to "1", unknown to "1")

        val state = order.uiState.value
        assertThat(state.lines.map { it.name to it.obstacle }).containsExactly(
            "Água com gás" to OrderObstacle.ProductDeleted,
            "Suco de uva" to null,
            "Vinho" to OrderObstacle.SupplierDeleted,
            null to OrderObstacle.ProductUnknown,
        )
        assertThat(state.canReview).isFalse()
        order.onPackagesChange(juice.id, "1")
        order.onReview()
        assertThat(order.uiState.value.messages.map { it.text }).containsExactly(message("• Suco de uva: 1 fardo (6 un)"))
    }

    /** A pull can bring a product before its supplier, which was not deleted then. */
    @Test
    fun aProductWhoseSupplierHasNotArrivedCannotBeOrderedUntilItDoes() = runTest {
        val late = aSupplier(name = "Cristal")
        val soda = aProduct(late.id, name = "Refrigerante")
        val newer = aCount()
        phone.database.productDao().upsert(soda)
        phone.database.countDao().insertIfAbsent(newer, listOf(anItem(newer.id, soda.id, quantity = 1)))
        val order = order(countId = newer.id)

        assertThat(order.loaded().lines.single().obstacle).isEqualTo(OrderObstacle.SupplierUnknown)

        phone.database.supplierDao().upsert(late)
        assertThat(order.stateWhere { it.lines.single().supplier == "Cristal" }.lines.single().obstacle).isNull()
    }

    /** Its field is gone, so nothing on the screen could take the refusal back. */
    @Test
    fun aRefusedNumberIsForgottenOnceItsProductIsDeleted() = runTest {
        val order = order()
        order.loaded()
        type(order, juice.id to "1,5")
        order.onReview()

        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))

        val state = order.stateWhere { state -> state.lines.any { it.obstacle != null } }
        assertThat(state.lines.map { it.refused }).containsExactly(false, false, false)
    }

    /** A pull can bring a delete while the manager types or reviews. */
    @Test
    fun aProductDeletedDuringTheReviewLeavesTheMessagesAndSaysSoInTheOrder() = runTest {
        val order = order()
        order.reviewed(water.id to "1", juice.id to "2", wine.id to "1")

        phone.database.productDao().upsert(water.copy(deletedAt = SessionFakes.NOW))
        order.stateWhere { state -> state.lines.first().obstacle != null }
        assertThat(order.uiState.value.messages.map { it.text })
            .containsExactly(message("• Suco de uva: 2 fardos (12 un)"), message("• Vinho: 1 un"))

        phone.database.supplierDao().upsert(boreal.copy(deletedAt = SessionFakes.NOW))
        val state = order.stateWhere { state -> state.lines.last().obstacle != null }
        assertThat(state.messages.map { it.supplier }).containsExactly("Aurora")
        assertThat(state.lines.map { it.obstacle })
            .containsExactly(OrderObstacle.ProductDeleted, null, OrderObstacle.SupplierDeleted)
    }

    @Test
    fun backFromTheReviewKeepsWhatWasTypedAndFollowsAChange() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")

        order.onBackToPackages()
        assertThat(order.uiState.value.reviewing).isFalse()
        assertThat(order.uiState.value.lines.map { it.packages }).containsExactly("", "2", "5")
        order.onPackagesChange(juice.id, "3")
        order.onReview()

        assertThat(order.uiState.value.messages.map { it.text })
            .containsExactly(message("• Suco de uva: 3 fardos (18 un)"), message("• Vinho: 5 un"))
    }

    @Test
    fun anEditedMessageChangesOnlyThatOne() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")

        order.onMessageChange(boreal.id, "Bom dia! 5 vinhos.")

        assertThat(order.uiState.value.messages.map { it.text to it.outdated })
            .containsExactly(message("• Suco de uva: 2 fardos (12 un)") to false, "Bom dia! 5 vinhos." to false)
    }

    /** What the manager typed is never lost to a change of the order: the review says that the two differ. */
    @Test
    fun anEditedMessageStaysAndIsOutdatedOnceItsOrderChanges() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")
        order.onMessageChange(aurora.id, "Bom dia! 12 sucos.")
        order.onMessageChange(boreal.id, "Bom dia! 5 vinhos.")

        order.change(juice.id, "3")
        assertThat(order.uiState.value.messages.map { it.text to it.outdated })
            .containsExactly("Bom dia! 12 sucos." to true, "Bom dia! 5 vinhos." to false)

        order.onMessageChange(aurora.id, "Bom dia! 12 sucos, por favor.")
        assertThat(order.uiState.value.messages.first().outdated).isTrue()

        order.change(juice.id, "2")
        assertThat(order.uiState.value.messages.map { it.outdated }).containsExactly(false, false)
    }

    @Test
    fun rebuildingAMessageFollowsTheOrderAgain() = runTest {
        val order = order()
        order.reviewed(juice.id to "2")
        order.onMessageChange(aurora.id, "Bom dia!")
        order.change(juice.id, "3")

        order.onRebuildMessage(aurora.id)

        assertThat(order.uiState.value.messages.single().let { it.text to it.outdated })
            .isEqualTo(message("• Suco de uva: 3 fardos (18 un)") to false)
        order.change(juice.id, "4")
        assertThat(order.uiState.value.messages.single().text).isEqualTo(message("• Suco de uva: 4 fardos (24 un)"))
    }

    /** Typing a letter and deleting it is no edit. */
    @Test
    fun anEditThatIsUndoneFollowsTheOrderAgain() = runTest {
        val order = order()
        order.reviewed(juice.id to "2")
        val built = order.uiState.value.messages.single().text
        order.onMessageChange(aurora.id, "$built ")
        order.onMessageChange(aurora.id, built)

        order.change(juice.id, "3")

        assertThat(order.uiState.value.messages.single().text).isEqualTo(message("• Suco de uva: 3 fardos (18 un)"))
    }

    @Test
    fun eachSupplierIsSentItsOwnMessageAndTheOrderStaysForTheNext() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")
        order.onMessageChange(aurora.id, "Bom dia & obrigado!")

        order.effects.test {
            order.onSend(aurora.id)
            assertThat(awaitItem()).isEqualTo(
                OrderEffect.OpenWhatsApp(aurora.id, "https://wa.me/5511900000000?text=Bom%20dia%20%26%20obrigado%21"),
            )
            assertThat(order.uiState.value.messages.map { it.opened }).containsExactly(false, false)
            order.onOpened(aurora.id)
            assertThat(order.uiState.value.messages.map { it.opened }).containsExactly(true, false)

            // Without a number, WhatsApp asks for the contact.
            order.onSend(boreal.id)
            assertThat(awaitItem())
                .isEqualTo(OrderEffect.OpenWhatsApp(boreal.id, WhatsAppLink.of(number = null, message("• Vinho: 5 un"))))
            order.onOpened(boreal.id)
            assertThat(order.uiState.value.messages.map { it.opened }).containsExactly(true, true)
            expectNoEvents()
        }
    }

    @Test
    fun copyingGivesTheMessageAsItShows() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")
        order.onMessageChange(aurora.id, "Bom dia!")

        order.effects.test {
            order.onCopy(aurora.id)
            assertThat(awaitItem()).isEqualTo(OrderEffect.Copy("Bom dia!"))
            order.onCopy(boreal.id)
            assertThat(awaitItem()).isEqualTo(OrderEffect.Copy(message("• Vinho: 5 un")))
        }
        assertThat(order.uiState.value.messages.map { it.opened }).containsExactly(false, false)
    }

    @Test
    fun aBlankMessageIsNeitherSentNorCopied() = runTest {
        val order = order()
        order.reviewed(juice.id to "2")
        order.onMessageChange(aurora.id, "  ")

        order.effects.test {
            assertThat(order.uiState.value.messages.single().canSend).isFalse()
            order.onSend(aurora.id)
            order.onCopy(aurora.id)

            expectNoEvents()
        }
    }

    @Test
    fun aPhoneThatCannotOpenTheLinkSaysSoUntilTheNextAttempt() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")

        order.onCannotOpen(aurora.id)
        assertThat(order.uiState.value.messages.map { it.cannotOpen to it.opened })
            .containsExactly(true to false, false to false)

        order.onSend(aurora.id)
        assertThat(order.uiState.value.messages.map { it.cannotOpen }).containsExactly(false, false)
    }

    /** An order left open past midnight goes with the date of the day it is sent. */
    @Test
    fun aMessageIsDatedWhenItIsSentOrCopiedOrTheManagerComesBack() = runTest {
        val clock = MovableClock(SessionFakes.NOW)
        val order = order(clock = clock)
        order.reviewed(wine.id to "5")

        order.effects.test {
            clock.advance(Duration.ofDays(1))
            order.onCopy(boreal.id)
            assertThat(awaitItem()).isEqualTo(OrderEffect.Copy(message("• Vinho: 5 un", date = "15/03/2026")))

            clock.advance(Duration.ofDays(1))
            order.onSend(boreal.id)
            assertThat(awaitItem()).isEqualTo(
                OrderEffect.OpenWhatsApp(boreal.id, WhatsAppLink.of(null, message("• Vinho: 5 un", date = "16/03/2026"))),
            )
        }
        clock.advance(Duration.ofDays(1))
        order.onResume()
        assertThat(order.uiState.value.messages.single().text).isEqualTo(message("• Vinho: 5 un", date = "17/03/2026"))
    }

    /** The notice is about the order, and a new day does not change it. */
    @Test
    fun aNewDayDoesNotMakeAnEditedMessageOutdated() = runTest {
        val clock = MovableClock(SessionFakes.NOW)
        val order = order(clock = clock)
        order.reviewed(juice.id to "2")
        order.onMessageChange(aurora.id, "Bom dia!")

        clock.advance(Duration.ofDays(1))
        order.onResume()

        assertThat(order.uiState.value.messages.single().let { it.text to it.outdated }).isEqualTo("Bom dia!" to false)
    }

    /** The supplier has the older order, and nothing else would say so. */
    @Test
    fun aSupplierWhoseOrderChangesAfterItWasOpenedIsMarkedUntilItIsOpenedAgain() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")
        order.onOpened(aurora.id)
        assertThat(order.changes()).containsExactly(false, false)

        order.change(wine.id, "6")
        assertThat(order.changes()).containsExactly(false, false)
        order.change(juice.id, "3")
        assertThat(order.changes()).containsExactly(true, false)
        order.change(juice.id, "2")
        assertThat(order.changes()).containsExactly(false, false)

        order.change(juice.id, "3")
        order.onOpened(aurora.id)
        assertThat(order.changes()).containsExactly(false, false)
    }

    /** An amount can be changed in the text too. */
    @Test
    fun aMessageEditedAfterItWasOpenedIsAChangeAndANewDayIsNot() = runTest {
        val clock = MovableClock(SessionFakes.NOW)
        val order = order(clock = clock)
        order.reviewed(juice.id to "2")
        order.onOpened(aurora.id)

        clock.advance(Duration.ofDays(1))
        order.onResume()
        assertThat(order.changes()).containsExactly(false)

        order.onMessageChange(aurora.id, "Bom dia! 3 fardos de suco.")
        assertThat(order.changes()).containsExactly(true)
        order.onOpened(aurora.id)
        assertThat(order.changes()).containsExactly(false)
        order.onRebuildMessage(aurora.id)
        assertThat(order.changes()).containsExactly(true)
    }

    /** It has no message any more, so its name says that it still has the older order. */
    @Test
    fun aSupplierOpenedAndThenLeftWithoutAnOrderIsNamed() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")
        order.onOpened(aurora.id)
        assertThat(order.uiState.value.withdrawn).isEmpty()

        order.change(juice.id, "0")
        assertThat(order.uiState.value.messages.map { it.supplier }).containsExactly("Boreal")
        assertThat(order.uiState.value.withdrawn).containsExactly("Aurora")

        order.change(juice.id, "2")
        assertThat(order.uiState.value.withdrawn).isEmpty()
        phone.database.supplierDao().upsert(aurora.copy(deletedAt = SessionFakes.NOW))
        assertThat(order.stateWhere { it.messages.size == 1 }.withdrawn).containsExactly("Aurora")
    }

    @Test
    fun whatWasOpenedIsStillKnownAfterTheEndOfTheProcess() = runTest {
        val saved = SavedStateHandle()
        val before = order(saved)
        before.reviewed(juice.id to "2", wine.id to "5")
        before.onOpened(aurora.id)
        before.onOpened(boreal.id)
        before.change(juice.id, "3")

        val after = order(saved.restored())
        after.loaded()

        assertThat(after.changes()).containsExactly(true, false)
    }

    @Test
    fun leavingWithPackagesTypedAsksFirst() = runTest {
        val order = order()
        order.loaded()
        order.onPackagesChange(juice.id, "2")

        order.onLeave()
        assertThat(order.uiState.value.leaving).isTrue()

        order.onStay()
        assertThat(order.uiState.value.leaving).isFalse()
        assertThat(order.uiState.value.lines.map { it.packages }).containsExactly("", "2", "")
    }

    /** What cannot be read was typed too. Zero and an empty field order nothing. */
    @Test
    fun onlyWhatWouldBeLostIsAskedAbout() = runTest {
        val order = order()
        order.loaded()
        val asked = listOf("", "0", "1,5").map { typed ->
            order.onPackagesChange(juice.id, typed)
            order.onLeave()
            order.uiState.value.leaving.also { order.onStay() }
        }

        assertThat(asked).containsExactly(false, false, true)
    }

    /** A pull can delete the only product with packages while the question is open. */
    @Test
    fun theQuestionClosesWhenThereIsNothingLeftToLose() = runTest {
        val order = order()
        order.loaded()
        order.onPackagesChange(juice.id, "2")
        order.onLeave()
        assertThat(order.uiState.value.leaving).isTrue()

        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))

        assertThat(order.stateWhere { state -> state.lines.any { it.obstacle != null } }.leaving).isFalse()
    }

    /** Android can end the process while the manager is in WhatsApp, and then restores the screen. */
    @Test
    fun theOrderSurvivesTheEndOfTheProcess() = runTest {
        val saved = SavedStateHandle()
        val before = order(saved)
        before.reviewed(juice.id to "2", wine.id to "5")
        before.onMessageChange(aurora.id, "Bom dia!")
        before.change(juice.id, "3")
        before.onOpened(aurora.id)

        val after = order(saved.restored())
        val state = after.loaded()

        assertThat(state.reviewing).isTrue()
        assertThat(state.lines.map { it.packages }).containsExactly("", "3", "5")
        assertThat(state.messages.map { listOf(it.text, it.outdated, it.opened) })
            .containsExactly(listOf("Bom dia!", true, true), listOf(message("• Vinho: 5 un"), false, false))
    }

    /** The other step, with what was not reviewed yet, a number that cannot be read included. */
    @Test
    fun whatIsBeingTypedSurvivesTheEndOfTheProcess() = runTest {
        val saved = SavedStateHandle()
        val before = order(saved)
        before.loaded()
        type(before, juice.id to "2", wine.id to "1,")

        val state = order(saved.restored()).loaded()

        assertThat(state.reviewing).isFalse()
        assertThat(state.lines.map { it.packages }).containsExactly("", "2", "1,")
    }

    @Test
    fun nothingOfAnOrderIsStoredOrQueued() = runTest {
        val order = order()
        order.reviewed(juice.id to "2")
        order.onSend(aurora.id)
        order.onOpened(aurora.id)

        assertThat(phone.database.outboxDao().pending()).isEmpty()
        assertThat(order().loaded().lines.map { it.packages }).containsExactly("", "", "")
    }

    /** The names, the number and the texts may not reach a log line (security.md). */
    @Test
    fun theTextsStayOutOfToString() = runTest {
        val order = order()
        order.reviewed(juice.id to "2", wine.id to "5")
        val state = order.uiState.value
        val effects = listOf(OrderEffect.Copy("Obrigado"), OrderEffect.OpenWhatsApp(aurora.id, "https://wa.me/5511?text=Obrigado"))
        val texts = listOf(state, state.lines, state.messages, effects).joinToString()

        assertThat(state.messages.size).isEqualTo(2)
        assertThat(listOf("Aurora", "90000", "Suco", "Obrigado", "wa.me").filter { it in texts }).isEmpty()
    }

    private fun message(vararg items: String, date: String = "14/03/2026"): String =
        (listOf("Olá! Segue o pedido de bebidas do restaurante ($date):") + items + "Obrigado!").joinToString("\n")

    private fun order(
        saved: SavedStateHandle = SavedStateHandle(),
        clock: Clock = SessionFakes.clock,
        countId: UUID = count.id,
    ) = OrderViewModel(
        countId,
        OrderRepository(phone.database),
        OrderMessageModule.orderMessage(ApplicationProvider.getApplicationContext<Context>(), clock),
        saved,
    ).also { opened += it }

    /** What Android keeps is a copy, not the handle itself. */
    private fun SavedStateHandle.restored() = SavedStateHandle(keys().associateWith { get<Any?>(it) })

    private fun type(order: OrderViewModel, vararg packages: Pair<UUID, String>) =
        packages.forEach { (product, typed) -> order.onPackagesChange(product, typed) }

    private suspend fun OrderViewModel.reviewed(vararg packages: Pair<UUID, String>) {
        loaded()
        type(this, *packages)
        onReview()
        assertThat(uiState.value.reviewing).isTrue()
    }

    /** Which messages are not what was opened in WhatsApp. */
    private fun OrderViewModel.changes(): List<Boolean> = uiState.value.messages.map { it.changed }

    /** Back to the products, another number, and the review again. */
    private fun OrderViewModel.change(productId: UUID, packages: String) {
        onBackToPackages()
        onPackagesChange(productId, packages)
        onReview()
    }

    private suspend fun OrderViewModel.loaded(): OrderUiState = stateWhere { it.loaded }

    /** Room answers on its own threads, so this waits on the real clock and not on the virtual one of runTest. */
    private suspend fun OrderViewModel.stateWhere(condition: (OrderUiState) -> Boolean): OrderUiState =
        withContext(Dispatchers.Default) { withTimeoutOrNull(5.seconds) { uiState.first(condition) } } ?: uiState.value
}
