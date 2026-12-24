package app.beverageinventory.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** Counts on an in-memory Room database (Robolectric). */
@RunWith(AndroidJUnit4::class)
class CountDaoTest {

    private val database = inMemoryDatabase()
    private val counts = database.countDao()

    @After
    fun closeDatabase() = database.close()

    @Test
    fun observersSeeACountWithItsOwnItems() = runTest {
        val count = aCount()
        val items = listOf(anItem(count.id, quantity = 0), anItem(count.id, quantity = 12, note = "2 trincadas"))
        val other = aCount()

        counts.observeAll().test {
            assertThat(awaitItem()).isEmpty()

            counts.insert(count, items)

            val stored = awaitItem().single()
            assertThat(stored.count).isEqualTo(count)
            assertThat(stored.items).containsExactlyInAnyOrder(*items.toTypedArray())

            counts.insert(other, listOf(anItem(other.id)))
            assertThat(awaitItem().single { it.count == count }.items)
                .containsExactlyInAnyOrder(*items.toTypedArray())
        }
    }

    @Test
    fun countsAreListedNewestFirst() = runTest {
        val older = aCount(countedAt = EDITED_AT.minusSeconds(60))
        val newest = aCount(countedAt = EDITED_AT.plusSeconds(60))
        val middle = aCount(countedAt = EDITED_AT)
        listOf(older, newest, middle).forEach { counts.insert(it, emptyList()) }

        assertThat(counts.observeAll().first().map { it.count }).containsExactly(newest, middle, older)
    }

    @Test
    fun aStoredCountIsNeverOverwritten() = runTest {
        val count = aCount()
        val item = anItem(count.id, quantity = 7)
        counts.insert(count, listOf(item))

        assertFailure {
            counts.insert(count.copy(countedAt = EDITED_AT.plusSeconds(1)), listOf(item.copy(quantity = 8)))
        }.isInstanceOf<SQLiteConstraintException>()

        assertThat(counts.observeAll().first()).containsExactly(CountWithItems(count, listOf(item)))
    }

    /** The server rejects such a count, so the device must not store it. */
    @Test
    fun aCountWithTwoLinesOfOneProductIsNotStored() = runTest {
        val count = aCount()
        val item = anItem(count.id, quantity = 7)

        assertFailure {
            counts.insert(count, listOf(item, anItem(count.id, productId = item.productId, quantity = 8)))
        }.isInstanceOf<SQLiteConstraintException>()

        assertThat(counts.observeAll().first()).isEmpty()
    }
}
