package app.beverageinventory.history

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.StockCountEntity
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anEdit
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.sync.CountHistoryRepository
import app.beverageinventory.data.sync.SendResult
import app.beverageinventory.data.sync.SendStatus
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.answered
import app.beverageinventory.testing.MainDispatcherRule
import app.beverageinventory.testing.awaitUntil
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** One count of the history, on the real database, outbox and sender (#66). */
@RunWith(AndroidJUnit4::class)
class CountDetailViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    /** 12:00 UTC is 09:00 in São Paulo, so the time shows on the phone's own clock. */
    private val clock = Clock.fixed(SessionFakes.NOW, ZoneId.of("America/Sao_Paulo"))

    private val me = UUID.randomUUID()

    /** A count of another phone is not in the outbox of this one: the server has it. */
    @Test
    fun aCountOfAnotherPhoneShowsItsProductsAndIsSent() = runTest {
        phone.signIn(me)
        val bruno = UserEntity(UUID.randomUUID(), "bruno", active = true)
        val aurora = aSupplier(name = "Distribuidora Aurora")
        val juice = aProduct(aurora.id, name = "Suco de uva")
        phone.database.userDao().upsert(bruno)
        phone.database.supplierDao().upsert(aurora)
        phone.database.productDao().upsert(juice)
        val count = StockCountEntity(UUID.randomUUID(), bruno.id, SessionFakes.NOW)
        val known = anItem(count.id, juice.id, quantity = 12, note = "2 trincadas")
        val unknown = anItem(count.id, quantity = 0)
        phone.database.countDao().insertIfAbsent(count, listOf(unknown, known))

        viewModel(count.id).uiState.test {
            assertThat(awaitLoaded()).isEqualTo(
                CountDetail(
                    author = "bruno",
                    time = "14/03/2026 09:00",
                    status = SendStatus.Sent,
                    products = listOf(
                        CountedProduct(juice.id, "Suco de uva", units = 12, note = "2 trincadas"),
                        CountedProduct(unknown.productId, name = null, units = 0, note = null),
                    ),
                ),
            )
        }
    }

    @Test
    fun aReportSaysItsStart() = runTest {
        phone.signIn(me)
        val report = aCount(countedAt = SessionFakes.NOW).copy(startedAt = SessionFakes.NOW.minusSeconds(1800))
        phone.database.countDao().insertIfAbsent(report, listOf(anItem(report.id)))

        viewModel(report.id).uiState.test {
            val shown = awaitLoaded()
            assertThat(shown.start).isEqualTo("14/03/2026 08:30")
            assertThat(shown.time).isEqualTo("09:00")
        }
    }

    // The edits (#135).

    @Test
    fun theAuthorSeesTheEditsNewestFirstAndCanMakeOne() = runTest {
        phone.signIn(me)
        val juice = aProduct(aSupplier().id, name = "Suco de uva")
        phone.database.productDao().upsert(juice)
        val count = phone.count(author = me, productId = juice.id)
        val first = anEdit(count, juice.id, newQuantity = 9, authorId = me)
        val manager = UserEntity(UUID.randomUUID(), "bruno", active = true)
        val second = anEdit(
            count, juice.id, newQuantity = 12, oldQuantity = 9, editedAt = SessionFakes.NOW.plusSeconds(3600), authorId = manager.id,
        )
        phone.counts.saveEdit(first)
        phone.database.userDao().upsert(manager)
        phone.database.countDao().insertEditIfAbsent(second)

        viewModel(count).uiState.test {
            val shown = awaitUntil { it.count?.edits?.size == 2 }.count!!
            assertThat(shown.canEdit).isTrue()
            assertThat(shown.products.map { it.units }).containsExactly(12)
            assertThat(shown.edits).containsExactly(
                ReportEdit(second.id, "Suco de uva", "bruno", "14/03/2026 10:00", 9, 12, SendStatus.Sent),
                ReportEdit(first.id, "Suco de uva", SessionFakes.USERNAME, "14/03/2026 09:01", 7, 9, SendStatus.Pending),
            )
        }
    }

    @Test
    fun theManagerSeesTheEditsOfAReportOfStaffAndCanMakeOne() = runTest {
        phone.signIn(me, role = "manager")
        val count = anEditedCountOfSomeoneElse()

        viewModel(count).uiState.test {
            val shown = awaitUntil { it.count?.edits?.isNotEmpty() == true }.count!!
            assertThat(shown.canEdit).isTrue()
        }
    }

    @Test
    fun otherStaffSeeTheUnitsOfNowWithoutTheEditsAndCannotMakeOne() = runTest {
        phone.signIn(me)
        val count = anEditedCountOfSomeoneElse()

        viewModel(count).uiState.test {
            val shown = awaitLoaded()
            assertThat(shown.products.map { it.units }).containsExactly(12)
            assertThat(shown.edits).isEmpty()
            assertThat(shown.canEdit).isFalse()
        }
    }

    @Test
    fun anEditTheServerRefusedStaysWithItsReasonAndDoesNotChangeTheUnits() = runTest {
        phone.signIn(me)
        val product = UUID.randomUUID()
        val count = phone.count(author = me, productId = product)
        phone.edit(count, author = me, productId = product)
        phone.resultOf = { if (it.type == "COUNT_EDIT") it.answered("invalid", "EDITED_AT_IN_FUTURE") else phone.appliedOnce(it) }

        viewModel(count).uiState.test {
            assertThat(awaitUntil { it.count?.edits?.size == 1 }.count!!.products.map { it.units }).containsExactly(12)

            assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

            val refused = awaitUntil { state ->
                state.count!!.edits.single().status is SendStatus.Rejected && state.count!!.products.single().units == 7
            }.count!!
            assertThat(refused.edits.single().status).isEqualTo(SendStatus.Rejected("EDITED_AT_IN_FUTURE"))
        }
    }

    /** Its edits would be refused too. What was already edited still shows. */
    @Test
    fun aReportTheServerRefusedCannotBeEdited() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me)
        phone.edit(count, author = me)
        phone.resultOf = { it.answered("invalid", "NO_ITEMS") }
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        viewModel(count).uiState.test {
            val shown = awaitLoaded()
            assertThat(shown.canEdit).isFalse()
            assertThat(shown.edits.map { it.status }).containsExactly(SendStatus.Rejected("NO_ITEMS"))
        }
    }

    /** As a pull stores them. */
    private suspend fun anEditedCountOfSomeoneElse(): UUID {
        val count = aCount()
        val item = anItem(count.id, quantity = 7)
        val edit = anEdit(count.id, item.productId, newQuantity = 12, authorId = count.authorId)
        phone.database.countDao().insertIfAbsent(count, listOf(item))
        phone.database.countDao().insertEditIfAbsent(edit)
        return count.id
    }

    /** The answer of the first push is lost, so the phone cannot know, and the resend is a duplicate. */
    @Test
    fun aCountOfThisPhoneIsPendingUntilTheServerAcknowledgesIt() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me)
        phone.count(author = me)

        viewModel(count).uiState.test {
            val pending = awaitLoaded()
            assertThat(pending.status).isEqualTo(SendStatus.Pending)
            assertThat(pending.author).isEqualTo(SessionFakes.USERNAME)
            // It works offline, also on a report that waits in the queue.
            assertThat(pending.canEdit).isTrue()

            phone.losesAnswers = true
            assertThat(phone.sender.send()).isEqualTo(SendResult.TryAgain)
            expectNoEvents()

            phone.losesAnswers = false
            assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
            assertThat(awaitItem().count).isEqualTo(pending.copy(status = SendStatus.Sent))
        }
    }

    @Test
    fun aRejectedCountSaysTheReason() = runTest {
        phone.signIn(me)
        val count = phone.count(author = me)
        phone.resultOf = { it.answered("invalid", "UNKNOWN_PRODUCT") }
        assertThat(phone.sender.send()).isEqualTo(SendResult.Done)

        viewModel(count).uiState.test {
            assertThat(awaitLoaded().status).isEqualTo(SendStatus.Rejected("UNKNOWN_PRODUCT"))
        }
    }

    private fun viewModel(countId: UUID) =
        CountDetailViewModel(countId, CountHistoryRepository(phone.database, phone.sessions), clock)

    /** The first count after the loading state, which a StateFlow may skip (see SyncIndicatorViewModelTest). */
    private suspend fun ReceiveTurbine<CountDetailUiState>.awaitLoaded(): CountDetail {
        val shown = awaitItem().count ?: awaitItem().count
        assertThat(shown).isNotNull()
        return shown!!
    }
}
