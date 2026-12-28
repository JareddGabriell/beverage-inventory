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
import java.util.UUID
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

    /** Each product has its own latest count: a partial count leaves the others as they were. */
    @Test
    fun theLastCountOfEachProductIsTheOneOfItsNewestCount() = runTest {
        val supplier = aSupplier()
        val juice = aProduct(supplier.id, name = "Suco de uva")
        val water = aProduct(supplier.id, name = "Água com gás")
        val neverCounted = aProduct(supplier.id, name = "Chá gelado")
        listOf(juice, water, neverCounted).forEach { database.productDao().upsert(it) }
        val newer = aCount(countedAt = EDITED_AT.plusSeconds(60))
        val older = aCount(countedAt = EDITED_AT)
        // The newer one is stored first: a pull can bring an older count later.
        counts.insert(newer, listOf(anItem(newer.id, juice.id, quantity = 3)))
        counts.insert(older, listOf(anItem(older.id, juice.id, quantity = 20), anItem(older.id, water.id, quantity = 0)))

        assertThat(counts.observeLastCounts(supplier.id).first()).containsExactlyInAnyOrder(
            LastCount(juice.id, quantity = 3, countedAt = newer.countedAt),
            LastCount(water.id, quantity = 0, countedAt = older.countedAt),
        )
    }

    /** Two phones can count in the same millisecond. The history lists them by id (observeSummaries), so its first one wins. */
    @Test
    fun theLastCountOfTwoMadeAtTheSameTimeIsTheFirstOfTheHistory() = runTest {
        val product = aProduct(aSupplier().id)
        database.productDao().upsert(product)
        listOf(1, 2, 3).forEach { units ->
            val count = aCount(id = UUID(0, units.toLong()))
            counts.insert(count, listOf(anItem(count.id, product.id, quantity = units)))
        }

        val firstOfTheHistory = counts.observeLines(counts.observeSummaries().first().first().id).first().single().quantity
        assertThat(counts.observeLastCounts(product.supplierId).first().map { it.quantity })
            .containsExactly(firstOfTheHistory)
    }

    @Test
    fun theLastCountsAreOfTheProductsOfTheSupplierThatAreNotDeleted() = runTest {
        val supplier = aSupplier()
        val juice = aProduct(supplier.id)
        val deleted = aProduct(supplier.id, deletedAt = EDITED_AT)
        val ofAnother = aProduct(aSupplier().id)
        listOf(juice, deleted, ofAnother).forEach { database.productDao().upsert(it) }
        val count = aCount()
        counts.insert(count, listOf(juice, deleted, ofAnother).map { anItem(count.id, it.id) })

        assertThat(counts.observeLastCounts(supplier.id).first().map { it.productId }).containsExactly(juice.id)
    }

    @Test
    fun observersOfTheLastCountsSeeANewCount() = runTest {
        val product = aProduct(aSupplier().id)
        database.productDao().upsert(product)

        counts.observeLastCounts(product.supplierId).test {
            assertThat(awaitItem()).isEmpty()

            val count = aCount()
            counts.insert(count, listOf(anItem(count.id, product.id, quantity = 7)))

            assertThat(awaitItem()).containsExactly(LastCount(product.id, quantity = 7, countedAt = count.countedAt))
        }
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

    @Test
    fun theHistorySaysTheSupplierTheAuthorTheItemsAndIfThereAreNotes() = runTest {
        val aurora = aSupplier(name = "Distribuidora Aurora")
        val bruno = UserEntity(UUID.randomUUID(), "Bruno Lima", active = true)
        database.supplierDao().upsert(aurora)
        database.userDao().upsert(bruno)
        val plain = aCount(countedAt = EDITED_AT, authorId = bruno.id).copy(supplierId = aurora.id)
        val withNote = aCount(countedAt = EDITED_AT.plusSeconds(60), authorId = bruno.id).copy(supplierId = aurora.id)
        counts.insert(plain, listOf(anItem(plain.id)))
        counts.insert(withNote, listOf(anItem(withNote.id), anItem(withNote.id, note = "2 trincadas"), anItem(withNote.id)))

        assertThat(counts.observeSummaries().first()).containsExactly(
            CountSummary(withNote.id, aurora.name, bruno.id, bruno.name, withNote.countedAt, itemCount = 3, hasNotes = true),
            CountSummary(plain.id, aurora.name, bruno.id, bruno.name, plain.countedAt, itemCount = 1, hasNotes = false),
        )
    }

    /** The order of [CountDao.observeAll], which the last count of a product follows too. */
    @Test
    fun theHistoryIsNewestFirstAndCountsMadeAtTheSameTimeFollowTheirIds() = runTest {
        val second = aCount(id = UUID(0, 2))
        val first = aCount(id = UUID(0, 1))
        val older = aCount(countedAt = EDITED_AT.minusSeconds(60), id = UUID(0, 0))
        val newest = aCount(countedAt = EDITED_AT.plusSeconds(60), id = UUID(0, 3))
        listOf(second, older, newest, first).forEach { counts.insert(it, listOf(anItem(it.id))) }

        assertThat(counts.observeSummaries().first().map { it.id })
            .containsExactly(newest.id, first.id, second.id, older.id)
    }

    @Test
    fun theHistoryKeepsTheCountsOfDeletedSuppliersAndInactiveUsersAndOfUnknownOnes() = runTest {
        val deleted = aSupplier(name = "Bebidas Boreal", deletedAt = EDITED_AT)
        val inactive = UserEntity(UUID.randomUUID(), "Carla Dias", active = false)
        database.supplierDao().upsert(deleted)
        database.userDao().upsert(inactive)
        val known = aCount(countedAt = EDITED_AT.plusSeconds(60), authorId = inactive.id).copy(supplierId = deleted.id)
        val unknown = aCount()
        listOf(known, unknown).forEach { counts.insert(it, listOf(anItem(it.id))) }

        assertThat(counts.observeSummaries().first().map { it.supplierName to it.authorName })
            .containsExactly("Bebidas Boreal" to "Carla Dias", null to null)
    }

    @Test
    fun oneCountOfTheHistoryIsTheSameAsInTheList() = runTest {
        val count = aCount()
        val other = aCount()
        listOf(count, other).forEach { counts.insert(it, listOf(anItem(it.id))) }

        val listed = counts.observeSummaries().first().single { it.id == count.id }
        assertThat(counts.observeSummary(count.id).first()).isEqualTo(listed)
    }

    /** By name, as the language of the phone sorts: "Água" comes first. What this phone does not know comes last. */
    @Test
    fun theLinesOfACountAreItsOwnByProductNameWithTheDeletedProducts() = runTest {
        val supplier = aSupplier()
        val juice = aProduct(supplier.id, name = "Suco de uva")
        val water = aProduct(supplier.id, name = "Água com gás", deletedAt = EDITED_AT)
        listOf(juice, water).forEach { database.productDao().upsert(it) }
        val count = aCount()
        val other = aCount()
        val unknown = anItem(count.id, quantity = 1)
        val ofJuice = anItem(count.id, juice.id, quantity = 12)
        val ofWater = anItem(count.id, water.id, quantity = 0, note = "2 trincadas")
        counts.insert(count, listOf(unknown, ofJuice, ofWater))
        counts.insert(other, listOf(anItem(other.id, juice.id)))

        assertThat(counts.observeLines(count.id).first()).containsExactly(
            CountLine(ofWater.id, "Água com gás", quantity = 0, note = "2 trincadas"),
            CountLine(ofJuice.id, "Suco de uva", quantity = 12, note = null),
            CountLine(unknown.id, productName = null, quantity = 1, note = null),
        )
    }
}
