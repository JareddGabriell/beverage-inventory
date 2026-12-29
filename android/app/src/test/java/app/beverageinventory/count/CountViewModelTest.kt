package app.beverageinventory.count

import androidx.datastore.core.DataStore
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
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
import app.beverageinventory.domain.PackageType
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
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The count of the whole stock, on the real local data. */
@RunWith(AndroidJUnit4::class)
class CountViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = CatalogOnThisPhone(SessionFakes.clock)

    private val session = SessionFakes.session(role = "staff")
    private val store = InMemoryStore(session)
    private val supplier = aSupplier(name = "Aurora")

    private val another = aSupplier(name = "Boreal")

    /** Bundles of 6 units, from one supplier each. */
    private val juice = aProduct(supplier.id, name = "Suco de uva")
    private val water = aProduct(another.id, name = "Água com gás")

    private val opened = mutableListOf<CountViewModel>()

    /**
     * LANDMINE: a ViewModel left open still gets what Room emits, on Room's threads, while [main] resets
     * Dispatchers.Main. That race fails this test or the next one, now and then.
     */
    @After
    fun closeTheCounts() = runBlocking { opened.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }

    @Before
    fun storeTheCatalog() = runBlocking {
        listOf(supplier, another).forEach { phone.database.supplierDao().upsert(it) }
        listOf(juice, water).forEach { phone.database.productDao().upsert(it) }
    }

    /** By name, whatever the supplier: "Água" sorts as "Agua", before the beer. */
    @Test
    fun everyProductOfEverySupplierIsReadyToCountByName() = runTest {
        val beer = aProduct(supplier.id, name = "Cerveja").copy(packageType = PackageType.UNIT, unitsPerPackage = 1)
        phone.database.productDao().upsert(beer)
        phone.database.productDao().upsert(aProduct(another.id, name = "Chá gelado", deletedAt = SessionFakes.NOW))

        val state = count().loaded()

        assertThat(state.items).containsExactly(
            CountItem(water.id, "Água com gás", "Garrafa de 1 litro", PackageType.BUNDLE, unitsPerPackage = 6, supplier = "Boreal"),
            CountItem(beer.id, "Cerveja", "Garrafa de 1 litro", PackageType.UNIT, unitsPerPackage = 1, supplier = "Aurora"),
            CountItem(juice.id, "Suco de uva", "Garrafa de 1 litro", PackageType.BUNDLE, unitsPerPackage = 6, supplier = "Aurora"),
        )
        assertThat(state.shown).isEqualTo(state.items)
        assertThat(state.canSave).isFalse()
    }

    /** Also when the supplier is renamed during the count, and before a pull brings it to this phone. */
    @Test
    fun productsOfTheSameNameAreToldApartByTheirSupplier() = runTest {
        val sameName = aProduct(another.id, name = "Suco de uva")
        val early = aProduct(UUID.randomUUID(), name = "Vinho tinto")
        listOf(sameName, early).forEach { phone.database.productDao().upsert(it) }
        val count = count()
        count.loaded()
        count.onUnitsChange(sameName.id, "7")

        phone.database.supplierDao().upsert(another.copy(name = "Boreal Bebidas"))

        // Room answers from its own threads, so the limit is on the real clock.
        val state = withContext(Dispatchers.Default) {
            withTimeoutOrNull(5.seconds) { count.uiState.first { it.item(sameName.id).supplier == "Boreal Bebidas" } }
        } ?: count.uiState.value
        assertThat(state.items.associate { it.productId to it.supplier }).isEqualTo(
            mapOf(water.id to "Boreal Bebidas", juice.id to "Aurora", sameName.id to "Boreal Bebidas", early.id to null),
        )
        assertThat(state.item(sameName.id).units).isEqualTo("7")
    }

    @Test
    fun theSearchShowsTheProductsWithThatNameWhateverTheCaseAndTheAccents() = runTest {
        val count = count()
        count.loaded()

        count.uiState.test {
            assertThat(awaitItem().shown.map { it.productId }).containsExactly(water.id, juice.id)

            count.onSearchChange("agua")
            assertThat(awaitItem().shown.map { it.productId }).containsExactly(water.id)
            count.onSearchChange("agua x")
            assertThat(awaitItem().shown).isEmpty()
            count.onSearchChange("")
            assertThat(awaitItem().shown.map { it.productId }).containsExactly(water.id, juice.id)
        }
    }

    @Test
    fun whatWasTypedForAProductThatTheSearchHidesIsKeptAndSaved() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onAddNote(juice.id)
        count.onNoteChange(juice.id, "1 trincada")

        count.onSearchChange("agua")
        assertThat(count.uiState.value.shown.map { it.productId }).containsExactly(water.id)
        assertThat(count.uiState.value.canSave).isTrue()
        count.onUnitsChange(water.id, "0")
        count.onSave()
        count.uiState.first { it.saved }

        assertThat(storedCounts().single().items.map { Triple(it.productId, it.quantity, it.note) }.sortedBy { it.second })
            .containsExactly(Triple(water.id, 0, null), Triple(juice.id, 7, "1 trincada"))
    }

    /** The confirmation is about the whole stock: a search must not make an incomplete count look complete. */
    @Test
    fun theConfirmationCountsTheProductsThatTheSearchHides() = runTest {
        val count = count()
        count.loaded()
        count.onSearchChange("agua")
        count.onUnitsChange(water.id, "7")

        count.onSave()

        assertThat(count.uiState.value.leftOut).isEqualTo(1)
        assertThat(storedCounts()).isEmpty()
    }

    @Test
    fun aRefusedNumberThatTheSearchHidesComesBackIntoView() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "1,5")
        count.onSearchChange("agua")
        count.onUnitsChange(water.id, "7")

        count.onSave()

        val state = count.uiState.value
        assertThat(state.search).isEqualTo("")
        assertThat(state.shown.single { it.refused }.productId).isEqualTo(juice.id)
        assertThat(state.reveal).isEqualTo(juice.id)
        assertThat(storedCounts()).isEmpty()
        count.onScrolled()
        assertThat(count.uiState.value.reveal).isNull()
    }

    /** It is on the list already, maybe far up: the search stays, and the list goes to it. */
    @Test
    fun aRefusedNumberThatTheSearchShowsKeepsTheSearch() = runTest {
        val count = count()
        count.loaded()
        count.onSearchChange("agua")
        count.onUnitsChange(water.id, "1,5")

        count.onSave()

        assertThat(count.uiState.value.search).isEqualTo("agua")
        assertThat(count.uiState.value.reveal).isEqualTo(water.id)
    }

    @Test
    fun eachProductShowsItsLastCount() = runTest {
        storeACount(units = 11)

        val state = count().loaded()

        assertThat(state.item(juice.id).lastCount).isEqualTo(PreviousCount(units = 11, time = "14/03/2026 12:00"))
        assertThat(state.item(water.id).lastCount).isNull()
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
            while (!state.saved) state = awaitItem()
            cancelAndIgnoreRemainingEvents()
        }

        val saved = storedCounts().single()
        assertThat(saved.count).isEqualTo(
            StockCountEntity(
                id = saved.count.id,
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
        count.uiState.first { it.saved }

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
        val sessionRead = CompletableDeferred<Unit>()
        val count = count(sessionRead = sessionRead)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")

        count.onSave()
        count.onSave()
        sessionRead.complete(Unit)
        count.uiState.first { it.saved }
        count.onSave()
        count.onConfirmIncomplete()

        assertThat(storedCounts().size).isEqualTo(1)
        assertThat(phone.database.outboxDao().pending().size).isEqualTo(1)
    }

    /** The tab stays open: what was saved must not be saved again with the next count, nor come back with the process. */
    @Test
    fun theNextCountStartsEmptyOnceOneIsSaved() = runTest {
        val handle = SavedStateHandle()
        val count = count(handle)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onAddNote(juice.id)
        count.onNoteChange(juice.id, "1 trincada")
        count.onUnitsChange(water.id, "3")
        count.onSearchChange("agua")

        count.onSave()
        val state = count.uiState.first { it.saved }

        assertThat(state.items.map { it.units to it.note }).containsExactly("" to null, "" to null)
        assertThat(state.search).isEqualTo("")
        assertThat(state.canSave to state.unsaved).isEqualTo(false to false)
        assertThat(state.startOver).isTrue()
        count.onScrolled()
        assertThat(count.uiState.value.startOver).isFalse()
        val restored = count(copyOf(handle)).loaded()
        assertThat(restored.items.map { it.units to it.note }).containsExactly("" to null, "" to null)

        count.onUnitsChange(juice.id, "1")
        assertThat(count.uiState.value.saved).isFalse()
    }

    /**
     * Android keeps the saved state when the user leaves the app, which can be in the middle of a save. The count
     * would come back as typed, and saving it again would make a second one that nobody can remove.
     */
    @Test
    fun aCountSavedAfterAndroidKeptTheScreenDoesNotComeBack() = runTest {
        val handle = SavedStateHandle()
        val sessionRead = CompletableDeferred<Unit>()
        val before = count(handle, sessionRead)
        before.loaded()
        before.onUnitsChange(juice.id, "7")
        before.onUnitsChange(water.id, "3")
        before.onSearchChange("agua")
        before.onSave()
        val kept = copyOf(handle)
        sessionRead.complete(Unit)
        before.uiState.first { it.saved }

        val after = count(kept).loaded()

        assertThat(after.items.map { it.units }).containsExactly("", "")
        assertThat(after.search).isEqualTo("")
    }

    /** The process ended before the count was stored: what was typed is all there is. */
    @Test
    fun aSaveThatDidNotEndKeepsWhatWasTyped() = runTest {
        val handle = SavedStateHandle()
        val sessionRead = CompletableDeferred<Unit>()
        val before = count(handle, sessionRead)
        before.loaded()
        before.onUnitsChange(juice.id, "7")
        before.onUnitsChange(water.id, "3")
        before.onSave()

        val after = count(copyOf(handle)).loaded()

        assertThat(after.items.map { it.units }).containsExactly("3", "7")
        sessionRead.complete(Unit)
        before.uiState.first { it.saved }
    }

    /** Typed during the save, it would be in no count, and lost with the others once it ends. */
    @Test
    fun nothingIsTypedDuringTheSave() = runTest {
        val sessionRead = CompletableDeferred<Unit>()
        val count = count(sessionRead = sessionRead)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")
        count.onSave()

        count.onUnitsChange(juice.id, "78")

        assertThat(count.item(juice.id).units).isEqualTo("7")
        sessionRead.complete(Unit)
        count.uiState.first { it.saved }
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
        count.uiState.first { it.saved }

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

        before.onSearchChange("agua")

        val after = count(copyOf(saved))
        after.loaded()

        assertThat(after.item(juice.id).units to after.item(juice.id).note).isEqualTo("13" to null)
        assertThat(after.item(water.id).units to after.item(water.id).note).isEqualTo("" to "1 trincada")
        // Otherwise the typed products would come back hidden, with an empty search field.
        assertThat(after.uiState.value.search).isEqualTo("agua")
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
        assertThat(count.uiState.value.saved).isFalse()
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
    fun discardingEmptiesTheCountAndSavesNothing() = runTest {
        val handle = SavedStateHandle()
        val count = count(handle)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onAddNote(water.id)
        count.onSearchChange("suco")
        count.onLeave()

        count.onDiscard()

        val state = count.uiState.value
        assertThat(state.items.map { it.units to it.note }).containsExactly("" to null, "" to null)
        assertThat(state.leaving to state.unsaved).isEqualTo(false to false)
        assertThat(state.search to state.saved).isEqualTo("" to false)
        assertThat(storedCounts()).isEmpty()
        assertThat(count(copyOf(handle)).loaded().item(juice.id).units).isEqualTo("")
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
        count.uiState.first { it.saved }
    }

    /** With the product, what was typed is gone: the question makes no sense any more. */
    @Test
    fun theQuestionClosesWhenTheOnlyProductTypedIsDeleted() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onLeave()
        assertThat(count.uiState.value.leaving).isTrue()

        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))

        assertThat(count.uiState.first { it.items.size == 1 }.leaving).isFalse()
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

    /** The server takes it, as history. */
    @Test
    fun aProductDeletedDuringTheSaveStaysInTheCount() = runTest {
        val sessionRead = CompletableDeferred<Unit>()
        val count = count(sessionRead = sessionRead)
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "7")
        count.onSave()

        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))
        count.uiState.first { it.items.size == 1 }
        sessionRead.complete(Unit)
        count.uiState.first { it.saved }

        assertThat(storedCounts().single().items.map { it.productId }.toSet()).isEqualTo(setOf(juice.id, water.id))
    }

    /** A deleted product leaves the count, with what was typed for it. */
    @Test
    fun aProductDeletedOnAnotherPhoneIsNotSaved() = runTest {
        val count = count()
        count.loaded()
        count.onUnitsChange(juice.id, "7")
        count.onUnitsChange(water.id, "3")

        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))
        count.uiState.first { it.items.size == 1 }
        count.onSave()
        count.uiState.first { it.saved }

        assertThat(storedCounts().single().items.map { it.productId to it.quantity }).containsExactly(water.id to 3)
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

        assertThat(state.saved).isFalse()
        assertThat(state.item(juice.id).units).isEqualTo("7")
        assertThat(storedCounts()).isEmpty()
    }

    @Test
    fun theStateLeavesTheTypedValuesOutOfItsText() {
        val item = CountItem(juice.id, "Suco", "Garrafa", PackageType.BOX, 6, units = "777", note = "Trincada")
        val text = CountUiState(items = listOf(item), search = "Aurora").toString() + item

        assertThat(listOf("Aurora", "Suco", "Garrafa", "777", "Trincada").any { it in text.replace("${juice.id}", "") }).isFalse()
    }

    /** Room answers on its own thread, so the products come a moment after the screen opens. */
    private suspend fun CountViewModel.loaded() = uiState.first { it.loaded }

    private fun CountUiState.item(productId: UUID) =
        items.firstOrNull { it.productId == productId } ?: CountItem(productId, "missing", null, PackageType.UNIT, unitsPerPackage = 1)

    private fun CountViewModel.item(productId: UUID) = uiState.value.item(productId)

    private suspend fun storeACount(units: Int, productId: UUID = juice.id): CountWithItems {
        val count = aCount(countedAt = SessionFakes.NOW)
        val items = listOf(anItem(count.id, productId, quantity = units))
        phone.database.countDao().insert(count, items)
        return CountWithItems(count, items)
    }

    private suspend fun storedCounts(): List<CountWithItems> = phone.database.countDao().observeAll().first()

    /** What Android keeps is a copy, not the handle itself. */
    private fun copyOf(handle: SavedStateHandle) = SavedStateHandle(handle.keys().associateWith { handle.get<Any?>(it) })

    /** [sessionRead] holds a save back, at its first step, until it completes. */
    private fun count(
        saved: SavedStateHandle = SavedStateHandle(),
        sessionRead: Deferred<Unit> = CompletableDeferred(Unit),
    ) = CountViewModel(
        catalog = phone.catalog,
        counts = phone.counts,
        sessions = SessionRepository(FakeAuthApi(), HeldStore(store, sessionRead), SessionFakes.clock),
        clock = SessionFakes.clock,
        saved = saved,
    ).also { opened += it }

    private class HeldStore(store: DataStore<Session?>, read: Deferred<Unit>) : DataStore<Session?> by store {
        override val data: Flow<Session?> = store.data.onStart { read.await() }
    }
}
