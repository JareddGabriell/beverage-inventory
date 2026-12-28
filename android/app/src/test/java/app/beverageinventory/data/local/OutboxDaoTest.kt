package app.beverageinventory.data.local

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** The outbox on an in-memory Room database (Robolectric). */
@RunWith(AndroidJUnit4::class)
class OutboxDaoTest {

    private val database = inMemoryDatabase()
    private val outbox = database.outboxDao()

    @After
    fun closeDatabase() = database.close()

    @Test
    fun observersSeeEveryFieldOfANewEntry() = runTest {
        val entry = anOutboxEntry()

        outbox.observeAll().test {
            assertThat(awaitItem()).isEmpty()

            outbox.insert(entry)

            assertThat(awaitItem()).containsExactly(entry.copy(id = 1))
        }
    }

    /** The clock of a phone can go back; the order of the changes cannot. */
    @Test
    fun entriesKeepTheOrderTheyWereMadeInWhateverTheClockSays() = runTest {
        val first = anOutboxEntry(createdAt = EDITED_AT)
        val second = anOutboxEntry(createdAt = EDITED_AT.minusSeconds(3600))
        outbox.insert(first)
        outbox.insert(second)

        val expected = arrayOf(first.entityId, second.entityId)
        assertThat(outbox.pending().map { it.entityId }).containsExactly(*expected)
        assertThat(outbox.observeAll().first().map { it.entityId }).containsExactly(*expected)
    }

    @Test
    fun aRejectedEntryStaysWithItsReasonAndIsNoLongerPending() = runTest {
        outbox.insert(anOutboxEntry())
        outbox.insert(anOutboxEntry())
        val (rejected, waiting) = outbox.pending()

        outbox.reject(rejected.id, "forbidden")

        assertThat(outbox.pending()).containsExactly(waiting)
        assertThat(outbox.observeAll().first()).containsExactly(
            rejected.copy(status = OutboxStatus.REJECTED, rejectionReason = "forbidden"),
            waiting,
        )
    }

    @Test
    fun onlyEntriesStillToBeSentAreCounted() = runTest {
        assertThat(outbox.pendingCount()).isEqualTo(0)
        repeat(3) { outbox.insert(anOutboxEntry()) }

        outbox.reject(outbox.pending().first().id, "forbidden")

        assertThat(outbox.pendingCount()).isEqualTo(2)
    }

    @Test
    fun deletingAnAcknowledgedEntryKeepsTheOthers() = runTest {
        repeat(3) { outbox.insert(anOutboxEntry()) }
        val (first, acknowledged, last) = outbox.pending()

        outbox.delete(acknowledged.id)

        assertThat(outbox.pending()).containsExactly(first, last)
    }

    /** Otherwise a late acknowledgement of the old entry would delete the new one unsent. */
    @Test
    fun theIdOfADeletedEntryIsNeverUsedAgain() = runTest {
        outbox.insert(anOutboxEntry())
        val deleted = outbox.pending().single()
        outbox.delete(deleted.id)

        outbox.insert(anOutboxEntry())

        assertThat(outbox.pending().map { it.id }).containsExactly(deleted.id + 1)
    }

    @Test
    fun observersOfACountSeeItsEntryUntilItIsAcknowledged() = runTest {
        val count = UUID.randomUUID()
        outbox.insert(anOutboxEntry())
        outbox.insert(anOutboxEntry(entityId = count).copy(entityType = OutboxEntityType.COUNT))
        val entry = outbox.pending().last()

        outbox.observeCount(count).test {
            assertThat(awaitItem()).isEqualTo(entry)

            outbox.reject(entry.id, "NO_ITEMS")
            assertThat(awaitItem()).isEqualTo(entry.copy(status = OutboxStatus.REJECTED, rejectionReason = "NO_ITEMS"))

            outbox.delete(entry.id)
            assertThat(awaitItem()).isNull()
        }
    }
}
