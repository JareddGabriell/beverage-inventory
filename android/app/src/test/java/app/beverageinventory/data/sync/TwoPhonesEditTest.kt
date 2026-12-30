package app.beverageinventory.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.EDITED_AT
import app.beverageinventory.data.local.StockCountEditEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.anEdit
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.observeLines
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Two phones that edit the same product of a report offline, once both have synced (#135). */
@RunWith(AndroidJUnit4::class)
class TwoPhonesEditTest {

    @get:Rule
    val ofTheAuthor = SyncPhone()

    @get:Rule
    val ofTheManager = SyncPhone()

    private val author = UUID.randomUUID()
    private val manager = UUID.randomUUID()
    private val report = aCount(authorId = author)
    private val item = anItem(report.id, quantity = 7)

    /** Each phone has its own edit first and gets the other one later, so they arrive in opposite orders. */
    @Test
    fun bothPhonesEndWithTheUnitsOfTheNewestEditAndShowBoth() = runTest {
        val first = anEdit(report.id, item.productId, newQuantity = 9, editedAt = EDITED_AT.plusSeconds(60), authorId = author)
        val second = anEdit(report.id, item.productId, newQuantity = 12, editedAt = EDITED_AT.plusSeconds(90), authorId = manager)

        syncBoth(first, second)

        assertBothShow(units = 12, second, first)
    }

    @Test
    fun ofTwoEditsMadeAtTheSameTimeBothPhonesTakeTheSameOne() = runTest {
        // As signed numbers, the order of these two ids is the other one.
        val greater = anEdit(report.id, item.productId, newQuantity = 9, authorId = author, id = UUID(-1, 1))
        val lower = anEdit(report.id, item.productId, newQuantity = 12, authorId = manager, id = UUID(1, 1))

        syncBoth(greater, lower)

        assertBothShow(units = 9, greater, lower)
    }

    private suspend fun syncBoth(byTheAuthor: StockCountEditEntity, byTheManager: StockCountEditEntity) {
        ofTheAuthor.signIn(author)
        ofTheManager.signIn(manager, role = "manager")
        for ((phone, own, other) in listOf(
            Triple(ofTheAuthor, byTheAuthor, byTheManager),
            Triple(ofTheManager, byTheManager, byTheAuthor),
        )) {
            phone.database.countDao().insertIfAbsent(report, listOf(item))
            phone.counts.saveEdit(own)
            assertThat(phone.sender.send()).isEqualTo(SendResult.Done)
            // A pull brings back what this phone sent too.
            phone.pullAnswer = { page(listOf(other.pulled(), own.pulled()), cursor = "c1") }
            phone.puller.pull()
        }
    }

    private suspend fun assertBothShow(units: Int, vararg newestFirst: StockCountEditEntity) {
        for (phone in listOf(ofTheAuthor, ofTheManager)) {
            assertThat(phone.database.countDao().observeLines(report.id).first().map { it.quantity }).containsExactly(units)
            val shown = CountHistoryRepository(phone.database, phone.sessions).observeCount(report.id).first()!!
            assertThat(shown.edits.map { it.summary.id }).containsExactly(*newestFirst.map { it.id }.toTypedArray())
            assertThat(shown.edits.map { it.status }).containsExactly(SendStatus.Sent, SendStatus.Sent)
        }
    }
}
