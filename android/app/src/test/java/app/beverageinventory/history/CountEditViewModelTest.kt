package app.beverageinventory.history

import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.EditSummary
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anEdit
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.observeLines
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.SendResult
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.answered
import app.beverageinventory.testing.MainDispatcherRule
import app.beverageinventory.testing.MovableClock
import app.beverageinventory.testing.awaitUntil
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Duration
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The edit of one product of a report, on the real database, outbox and sender (#135). */
@RunWith(AndroidJUnit4::class)
class CountEditViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    private val clock = MovableClock(SessionFakes.NOW.plusSeconds(600))
    private val me = UUID.randomUUID()
    private val juice = aProduct(aSupplier().id, name = "Suco de uva")
    private val water = aProduct(aSupplier().id, name = "Água com gás")

    @Before
    fun storeTheProducts() = runBlocking {
        listOf(juice, water).forEach { phone.database.productDao().upsert(it) }
    }

    /** Offline, on a report that is still in the queue. The report itself never changes. */
    @Test
    fun aSaveAddsOneEditWithItsOutboxEntryAndLeavesTheReportAsItWas() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val report = phone.database.countDao().observeAll().first()
        val editor = editor(count)

        editor.uiState.test {
            val shown = awaitUntil { it.loaded }
            assertThat(shown).isEqualTo(CountEditUiState(loaded = true, product = "Suco de uva", current = 7))
            assertThat(shown.canSave).isFalse()

            editor.onUnitsChange(" 12 ")
            assertThat(awaitItem().canSave).isTrue()
            editor.onSave()
            awaitSaved()
        }

        val edit = edits(count).single()
        assertThat(phone.database.countDao().observeAll().first()).isEqualTo(report)
        assertThat(edit).isEqualTo(
            EditSummary(edit.id, "Suco de uva", me, null, 7, 12, editedAt = clock.now, OutboxStatus.PENDING, null),
        )
        assertThat(phone.queue().map { it.entityType }).containsExactly(OutboxEntityType.COUNT, OutboxEntityType.COUNT_EDIT)
        assertThat(phone.queue().last().entityId).isEqualTo(edit.id)
        assertThat(phone.queue().last().authorId).isEqualTo(me)
    }

    @Test
    fun theSameUnitsRecordNothing() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count)

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("007")
            editor.onSave()
            awaitSaved()
        }

        assertThat(edits(count)).isEmpty()
        assertThat(phone.queue().map { it.entityType }).containsExactly(OutboxEntityType.COUNT)
    }

    @Test
    fun aNumberThatCannotBeReadIsRefusedUntilItChanges() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count)

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("1,5")
            editor.onSave()
            assertThat(awaitUntil { it.refused }.units).isEqualTo("1,5")

            editor.onUnitsChange("15")
            assertThat(awaitItem().refused).isFalse()
        }

        assertThat(edits(count)).isEmpty()
    }

    @Test
    fun aProductLeftOutOfTheReportIsAddedWithoutAnOldValue() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count, water.id)

        editor.uiState.test {
            assertThat(awaitUntil { it.loaded }).isEqualTo(CountEditUiState(loaded = true, product = "Água com gás", current = null))
            editor.onUnitsChange("0")
            editor.onSave()
            awaitSaved()
        }

        assertThat(edits(count).single().oldQuantity).isNull()
        assertThat(edits(count).single().newQuantity).isEqualTo(0)
    }

    /** The old value is what the author saw, so it is the one of the other phone, which stays in the record. */
    @Test
    fun anEditOfAnotherPhoneShowsWhileTypingAndKeepsWhatWasTyped() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count)

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("1")
            phone.database.countDao().insertEditIfAbsent(anEdit(count, juice.id, newQuantity = 9))
            assertThat(awaitUntil { it.current == 9 }.units).isEqualTo("1")
            editor.onUnitsChange("10")
            editor.onSave()
            awaitSaved()
        }

        assertThat(edits(count).map { it.oldQuantity to it.newQuantity }).containsExactly(9 to 10, 7 to 9)
    }

    @Test
    fun anEditIsNewerThanTheLastOneAlsoWhenTheClockMovedBack() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        save(count, "9")
        clock.advance(Duration.ofHours(-5))

        save(count, "12")

        assertThat(edits(count).map { it.newQuantity }).containsExactly(12, 9)
        assertThat(phone.database.countDao().observeLines(count).first().single().quantity).isEqualTo(12)
    }

    @Test
    fun twoTapsOnTheSaveMakeOneEdit() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count)

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("12")
            editor.onSave()
            editor.onSave()
            awaitUntil { it.finished }
            editor.onSave()
            cancelAndIgnoreRemainingEvents()
        }

        assertThat(edits(count).map { it.newQuantity }).containsExactly(12)
    }

    @Test
    fun aReportTheServerRefusesMeanwhileCannotBeSaved() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count)

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("12")
            phone.resultOf = { it.answered("invalid", "NO_ITEMS") }
            assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
            assertThat(awaitUntil { it.reportRefused }.canSave).isFalse()
            editor.onSave()
        }

        assertThat(edits(count)).isEmpty()
    }

    /** The detail does not offer it, and the server would refuse it. */
    @Test
    fun otherStaffCannotEditAReport() = runTest {
        phone.signIn(me)
        val count = aCount()
        phone.database.countDao().insertIfAbsent(count, listOf(anItem(count.id, juice.id)))

        editor(count.id).uiState.test { assertThat(awaitUntil { it.finished }.canSave).isFalse() }
    }

    @Test
    fun theManagerEditsAReportOfStaff() = runTest {
        phone.signIn(me, role = "manager")
        val count = aCount()
        phone.database.countDao().insertIfAbsent(count, listOf(anItem(count.id, juice.id)))

        save(count.id, "3")

        assertThat(edits(count.id).map { it.authorId }).containsExactly(me)
    }

    /** The screen stays open to say why, with the name and what was typed. */
    @Test
    fun aProductDeletedMeanwhileIsNotAddedToTheReport() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count, water.id)

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("12")
            phone.database.productDao().upsert(water.copy(deletedAt = SessionFakes.NOW))
            val deleted = awaitUntil { it.productDeleted }
            assertThat(deleted.canSave).isFalse()
            assertThat(deleted.finished).isFalse()
            assertThat(deleted.product).isEqualTo("Água com gás")
            assertThat(deleted.units).isEqualTo("12")
            editor.onSave()
        }

        assertThat(edits(count)).isEmpty()
    }

    @Test
    fun aDeletedProductThatTheReportHasCanStillBeCorrected() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        phone.database.productDao().upsert(juice.copy(deletedAt = SessionFakes.NOW))

        save(count, "12")

        assertThat(edits(count).map { it.newQuantity }).containsExactly(12)
    }

    @Test
    fun goingBackDuringASaveDoesNotUndoIt() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me, productId = juice.id)
        val editor = editor(count)
        val screen = ViewModelStore().apply { put("edit", editor) }

        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange("12")
            editor.onSave()
            screen.clear()
            awaitSaved()
        }

        assertThat(edits(count).map { it.newQuantity }).containsExactly(12)
        assertThat(phone.queue().map { it.entityType }).containsExactly(OutboxEntityType.COUNT, OutboxEntityType.COUNT_EDIT)
    }

    private suspend fun save(count: UUID, units: String) {
        val editor = editor(count)
        editor.uiState.test {
            awaitUntil { it.loaded }
            editor.onUnitsChange(units)
            editor.onSave()
            awaitSaved()
        }
    }

    /** The units of now change too, before or after the end of the save. */
    private suspend fun ReceiveTurbine<CountEditUiState>.awaitSaved() {
        awaitUntil { it.finished }
        cancelAndIgnoreRemainingEvents()
    }

    /** The edits as they are stored, newest first. */
    private suspend fun edits(count: UUID): List<EditSummary> = phone.database.countDao().observeEdits(count).first()

    private fun editor(count: UUID, productId: UUID = juice.id) = CountEditViewModel(
        countId = count,
        productId = productId,
        history = CountHistoryRepository(phone.database, phone.sessions),
        catalog = phone.catalog,
        counts = phone.counts,
        sessions = phone.sessions,
        clock = clock,
    )
}
