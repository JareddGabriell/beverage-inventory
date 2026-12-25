package app.beverageinventory.count

import androidx.datastore.core.DataStore
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.CountPayload
import app.beverageinventory.data.local.CountWithItems
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.StockCountEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.supplier.CatalogOnThisPhone
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The count of a supplier, on the real local data. */
@RunWith(AndroidJUnit4::class)
class SupplierCountViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val session = SessionFakes.session(role = "staff")
    private val store = InMemoryStore(session)
    private val supplier = aSupplier(name = "Aurora")

    /** 6 units per package, minimum 10. */
    private val juice = aProduct(supplier.id, name = "Suco de uva")
    private val water = aProduct(supplier.id, name = "Água com gás").copy(minStock = null, targetStock = null)

    @Before
    fun storeTheCatalog() = runBlocking {
        phone.database.supplierDao().upsert(supplier)
        listOf(juice, water).forEach { phone.database.productDao().upsert(it) }
    }

    @Test
    fun theProductsOfTheSupplierAreReadyToCount() = runTest {
        phone.database.productDao().upsert(aProduct(UUID.randomUUID(), name = "De outro fornecedor"))

        val state = count().loaded()

        assertThat(state.supplierName).isEqualTo("Aurora")
        assertThat(state.items).containsExactly(
            CountItem(water.id, "Água com gás", "Garrafa de 1 litro", unitsPerPackage = 6),
            CountItem(juice.id, "Suco de uva", "Garrafa de 1 litro", unitsPerPackage = 6),
        )
        assertThat(state.canSave).isFalse()
    }

    @Test
    fun eachProductShowsItsLastCount() = runTest {
        storeACount(units = 11)

        val state = count().loaded()

        assertThat(state.item(juice.id).lastCount).isEqualTo(PreviousCount(units = 11, time = "14/03/2026 12:00"))
        assertThat(state.item(juice.id).reachedMinimum).isNull()
        assertThat(state.item(water.id).lastCount).isNull()
    }

    @Test
    fun aProductAtItsMinimumRaisesAnAlert() = runTest {
        storeACount(units = 10)

        assertThat(count().loaded().item(juice.id).reachedMinimum).isEqualTo(10)
    }

    @Test
    fun aProductWithoutAMinimumRaisesNoAlert() = runTest {
        storeACount(units = 0, productId = water.id)

        assertThat(count().loaded().item(water.id).reachedMinimum).isNull()
    }

    @Test
    fun onePackageMoreAddsItsUnits() = runTest {
        val count = count()
        count.loaded()

        count.onAddPackage(juice.id)
        assertThat(count.item(juice.id).units).isEqualTo("6")
        count.onUnitsChange(juice.id, "10")
        count.onAddPackage(juice.id)

        assertThat(count.item(juice.id).units).isEqualTo("16")
        assertThat(count.item(water.id).units).isEqualTo("")
    }

    /** The tap has to answer with something, and never with a number nobody typed. */
    @Test
    fun aPackageAddedToWhatCannotBeReadKeepsItAndRefusesIt() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "1,5")

        count.onAddPackage(juice.id)

        assertThat(count.item(juice.id).units).isEqualTo("1,5")
        assertThat(count.item(juice.id).refused).isTrue()
    }

    @Test
    fun aCompleteCountIsSavedAndQueuedByTheSignedInUser() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onAddNote(juice.id)
        count.onNoteChange(juice.id, " 1 trincada ")
        count.onUnitsChange(water.id, "0")
        count.onAddNote(water.id)

        count.uiState.test(timeout = 10.seconds) {
            assertThat(awaitItem().canSave).isTrue()
            count.onSave()
            val saving = awaitItem()
            assertThat(saving.saving).isTrue()
            assertThat(saving.canSave).isFalse()
            // The last counts change too, before or after the end of the save.
            var state = awaitItem()
            while (!state.finished) state = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }

        val saved = storedCounts().single()
        assertThat(saved.count).isEqualTo(
            StockCountEntity(
                id = saved.count.id,
                supplierId = supplier.id,
                authorId = UUID.fromString(session.userId),
                countedAt = SessionFakes.NOW,
            ),
        )
        // A blank note is no note.
        assertThat(saved.items.map { Triple(it.productId, it.quantity, it.note) }.sortedBy { it.second })
            .containsExactly(Triple(water.id, 0, null), Triple(juice.id, 7, "1 trincada"))
        val entry = phone.database.outboxDao().pending().single()
        assertThat(entry.entityType to entry.entityId).isEqualTo(OutboxEntityType.COUNT to saved.count.id)
        assertThat(entry.authorId).isEqualTo(UUID.fromString(session.userId))
        assertThat(Json.decodeFromString<CountPayload>(entry.payload).items.map { it.quantity }.sorted())
            .containsExactly(0, 7)
    }

    @Test
    fun anIncompleteCountAsksFirst() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")

        count.onSave()
        assertThat(count.uiState.value.leftOut).isEqualTo(1)
        assertThat(count.uiState.value.saving).isFalse()
        count.onDismissIncomplete()
        count.onConfirmIncomplete()

        assertThat(count.uiState.value.leftOut).isNull()
        assertThat(count.uiState.value.saving).isFalse()
        assertThat(count.item(juice.id).units).isEqualTo("7")
        assertThat(storedCounts()).isEmpty()
    }

    /** With its note: a line needs a quantity. */
    @Test
    fun aConfirmedIncompleteCountLeavesTheEmptyProductsOut() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onAddNote(water.id)
        count.onNoteChange(water.id, "Não achei")
        count.onSave()

        count.onConfirmIncomplete()
        count.uiState.first { it.finished }

        assertThat(storedCounts().single().items.map { it.productId to it.quantity }).containsExactly(juice.id to 7)
    }

    /** The server refuses a count without a line. */
    @Test
    fun aCountWithNothingTypedCannotBeSaved() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "  ")
        count.onAddNote(juice.id)
        count.onNoteChange(juice.id, "Não achei")

        assertThat(count.uiState.value.canSave).isFalse()
        count.onSave()

        assertThat(count.uiState.value.leftOut).isNull()
        assertThat(storedCounts()).isEmpty()
    }

    @Test
    fun unitsThatAreNotAWholeNumberAreRefusedAndNothingIsSaved() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "1,5")
        assertThat(count.item(juice.id).refused).isFalse()

        count.onSave()

        assertThat(count.item(juice.id).refused).isTrue()
        assertThat(count.item(water.id).refused).isFalse()
        assertThat(count.uiState.value.leftOut).isNull()
        assertThat(count.uiState.value.saving).isFalse()
        assertThat(storedCounts()).isEmpty()

        count.onUnitsChange(juice.id, "1")
        assertThat(count.item(juice.id).refused).isFalse()
    }

    @Test
    fun aDoubleTapSavesOneCount() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")

        count.onSave()
        count.onSave()
        count.uiState.first { it.finished }
        count.onSave()
        count.onConfirmIncomplete()

        assertThat(storedCounts().size).isEqualTo(1)
        assertThat(phone.database.outboxDao().pending().size).isEqualTo(1)
    }

    /** Counts are append-only: a correction is another count, and the first one stays as it was. */
    @Test
    fun aSecondCountDoesNotChangeTheFirst() = runTest {
        val first = storeACount(units = 11)
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")

        count.onSave()
        count.uiState.first { it.finished }

        val stored = storedCounts()
        assertThat(stored.size).isEqualTo(2)
        assertThat(stored.single { it.count.id == first.count.id }).isEqualTo(first)
    }

    /** A pull can change the catalog while the user walks along the shelves. */
    @Test
    fun aChangeOfTheCatalogKeepsWhatWasTyped() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onAddNote(juice.id)
        count.onNoteChange(juice.id, "1 trincada")

        phone.database.productDao().upsert(juice.copy(name = "Suco de uva integral", unitsPerPackage = 12))
        phone.database.productDao().upsert(water.copy(deletedAt = SessionFakes.NOW))
        val item = count.uiState.first { it.items.size == 1 && it.items.single().unitsPerPackage == 12 }.items.single()

        assertThat(item.name).isEqualTo("Suco de uva integral")
        assertThat(item.units to item.note).isEqualTo("7" to "1 trincada")
    }

    /** Android can end the process while the user looks at another app, and then restores the screen. */
    @Test
    fun whatWasTypedSurvivesTheEndOfTheProcess() = runTest {
        val saved = SavedStateHandle()
        val before = count(saved)
        before.loaded()
        before.onUnitsChange(juice.id, "7")
        before.onAddPackage(juice.id)
        before.onAddNote(water.id)
        before.onNoteChange(water.id, "1 trincada")

        // What Android keeps is a copy, not the handle itself.
        val after = count(SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }))
        after.loaded()

        assertThat(after.item(juice.id).units to after.item(juice.id).note).isEqualTo("13" to null)
        assertThat(after.item(water.id).units to after.item(water.id).note).isEqualTo("" to "1 trincada")
    }

    @Test
    fun leavingWithSomethingTypedAsksFirst() = runTest {
        val count = count()
        count.loaded()
        assertThat(count.uiState.value.unsaved).isFalse()

        count.onUnitsChange(juice.id, "7")
        assertThat(count.uiState.value.unsaved).isTrue()
        count.onLeave()
        assertThat(count.uiState.value.leaving).isTrue()

        count.onStay()
        assertThat(count.uiState.value.leaving to count.item(juice.id).units).isEqualTo(false to "7")
        assertThat(count.uiState.value.finished).isFalse()
    }

    /** A note is typed too, and an empty one is nothing to lose. */
    @Test
    fun aNoteAloneIsUnsavedToo() = runTest {
        val count = count()
        count.loaded()
        count.onAddNote(juice.id)
        assertThat(count.uiState.value.unsaved).isFalse()

        count.onNoteChange(juice.id, "1 trincada")

        assertThat(count.uiState.value.unsaved).isTrue()
    }

    @Test
    fun discardingClosesTheScreenAndSavesNothing() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onLeave()

        count.onDiscard()

        assertThat(count.uiState.value.finished).isTrue()
        assertThat(count.uiState.value.leaving to count.uiState.value.unsaved).isEqualTo(false to false)
        assertThat(storedCounts()).isEmpty()
    }

    /** The save goes on without the screen, so there is nothing to lose. */
    @Test
    fun leavingDuringTheSaveDoesNotAsk() = runTest {
        val sessionRead = CompletableDeferred<Unit>()
        val count = count(sessionRead = sessionRead)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")
        assertThat(count.uiState.value.unsaved).isTrue()

        count.onSave()

        assertThat(count.uiState.value.saving to count.uiState.value.unsaved).isEqualTo(true to false)
        sessionRead.complete(Unit)
        count.uiState.first { it.finished }
    }

    /** With the supplier, what was typed is gone: the question makes no sense any more. */
    @Test
    fun theQuestionClosesWhenTheSupplierIsDeleted() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onLeave()
        assertThat(count.uiState.value.leaving).isTrue()

        phone.database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW))

        assertThat(count.uiState.first { it.gone }.leaving).isFalse()
    }

    /** The confirmation is about the products of now, not of when it opened. */
    @Test
    fun theConfirmationFollowsAChangeOfTheCatalog() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onSave()

        phone.database.productDao().upsert(aProduct(supplier.id, name = "Chá gelado"))
        assertThat(count.uiState.first { it.items.size == 3 }.leftOut).isEqualTo(2)

        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))
        val nothingTyped = count.uiState.first { it.items.size == 2 }
        assertThat(nothingTyped.leftOut).isNull()
    }

    /** The user asked for it: leaving at once does not undo it. */
    @Test
    fun leavingTheScreenDuringTheSaveKeepsTheCount() = runTest {
        val sessionRead = CompletableDeferred<Unit>()
        val count = count(sessionRead = sessionRead)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")
        val screen = ViewModelStore().apply { put("count", count) }
        count.onSave()

        screen.clear()
        sessionRead.complete(Unit)

        val stored = withContext(Dispatchers.Default) {
            withTimeoutOrNull(5.seconds) { phone.database.countDao().observeAll().first { it.isNotEmpty() } }
        }
        assertThat(stored?.size).isEqualTo(1)
    }

    /** The server takes that count, so the screen must not say that nothing was saved. */
    @Test
    fun aSupplierDeletedDuringTheSaveDoesNotTakeTheCountBack() = runTest {
        val sessionRead = CompletableDeferred<Unit>()
        val count = count(sessionRead = sessionRead)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")
        count.onSave()

        phone.database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW))
        // By the time a screen opened later knows of the delete, this one was told too.
        count().uiState.first { it.gone }
        assertThat(count.uiState.value.gone).isFalse()

        sessionRead.complete(Unit)
        assertThat(count.uiState.first { it.finished }.gone).isFalse()
        assertThat(storedCounts().size).isEqualTo(1)
    }

    @Test
    fun theCountOfASupplierDeletedOnAnotherPhoneIsNotSaved() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onSave()

        phone.database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW))
        val state = count.uiState.first { it.gone }
        assertThat(state.canSave).isFalse()
        assertThat(state.leftOut).isNull()
        count.onSave()
        count.onConfirmIncomplete()

        assertThat(count.uiState.value.saving).isFalse()
        assertThat(storedCounts()).isEmpty()
    }

    /** The server refuses a longer note (PushRules), and the count would never leave this phone. */
    @Test
    fun theNoteStopsAtTheLimitOfTheServer() = runTest {
        val count = count()
        count.loaded()

        count.onNoteChange(juice.id, "a".repeat(2001))

        assertThat(count.item(juice.id).note?.length).isEqualTo(2000)
    }

    /** The session can end with the count open; the app root then shows the login. */
    @Test
    fun nothingIsSavedOnceNobodyIsSignedIn() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")
        store.data.value = null

        count.onSave()
        val state = count.uiState.first { !it.saving }

        assertThat(state.finished).isFalse()
        assertThat(state.item(juice.id).units).isEqualTo("7")
        assertThat(storedCounts()).isEmpty()
    }

    @Test
    fun theStateLeavesTheTypedValuesOutOfItsText() {
        val item = CountItem(juice.id, "Suco", "Garrafa", 6, units = "777", note = "Trincada")
        val text = SupplierCountUiState(supplierName = "Aurora", items = listOf(item)).toString() + item

        assertThat(listOf("Aurora", "Suco", "Garrafa", "777", "Trincada").any { it in text.replace("${juice.id}", "") }).isFalse()
    }

    /** Room answers on its own thread, so the products come a moment after the screen opens. */
    private suspend fun SupplierCountViewModel.loaded() = uiState.first { it.supplierName != null }

    private fun SupplierCountUiState.item(productId: UUID) =
        items.firstOrNull { it.productId == productId } ?: CountItem(productId, "missing", null, unitsPerPackage = 1)

    private fun SupplierCountViewModel.item(productId: UUID) = uiState.value.item(productId)

    private suspend fun storeACount(units: Int, productId: UUID = juice.id): CountWithItems {
        val count = aCount(countedAt = SessionFakes.NOW).copy(supplierId = supplier.id)
        val items = listOf(anItem(count.id, productId, quantity = units))
        phone.database.countDao().insert(count, items)
        return CountWithItems(count, items)
    }

    private suspend fun storedCounts(): List<CountWithItems> = phone.database.countDao().observeAll().first()

    /** [sessionRead] holds a save back, at its first step, until it completes. */
    private fun count(
        saved: SavedStateHandle = SavedStateHandle(),
        sessionRead: Deferred<Unit> = CompletableDeferred(Unit),
    ) = SupplierCountViewModel(
        supplierId = supplier.id,
        catalog = phone.catalog,
        counts = phone.counts,
        sessions = SessionRepository(FakeAuthApi(), HeldStore(store, sessionRead), SessionFakes.clock),
        clock = SessionFakes.clock,
        saved = saved,
    )

    private class HeldStore(store: DataStore<Session?>, read: Deferred<Unit>) : DataStore<Session?> by store {
        override val data: Flow<Session?> = store.data.onStart { read.await() }
    }
}
