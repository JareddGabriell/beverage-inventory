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

        assertThat(counts.observeLastCounts().first()).containsExactlyInAnyOrder(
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
        assertThat(counts.observeLastCounts().first().map { it.quantity })
            .containsExactly(firstOfTheHistory)
    }

    @Test
    fun theLastCountsAreOfTheProductsOfEverySupplierThatAreNotDeleted() = runTest {
        val supplier = aSupplier()
        val juice = aProduct(supplier.id)
        val deleted = aProduct(supplier.id, deletedAt = EDITED_AT)
        val ofAnother = aProduct(aSupplier().id)
        listOf(juice, deleted, ofAnother).forEach { database.productDao().upsert(it) }
        val count = aCount()
        counts.insert(count, listOf(juice, deleted, ofAnother).map { anItem(count.id, it.id) })

        assertThat(counts.observeLastCounts().first().map { it.productId })
            .containsExactlyInAnyOrder(juice.id, ofAnother.id)
    }

    @Test
    fun observersOfTheLastCountsSeeANewCount() = runTest {
        val product = aProduct(aSupplier().id)
        database.productDao().upsert(product)

        counts.observeLastCounts().test {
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
    fun theHistorySaysTheAuthorTheItemsAndIfThereAreNotes() = runTest {
        val bruno = UserEntity(UUID.randomUUID(), "bruno", active = true)
        database.userDao().upsert(bruno)
        val plain = aCount(countedAt = EDITED_AT, authorId = bruno.id)
        val withNote = aCount(countedAt = EDITED_AT.plusSeconds(60), authorId = bruno.id)
        counts.insert(plain, listOf(anItem(plain.id)))
        counts.insert(withNote, listOf(anItem(withNote.id), anItem(withNote.id, note = "2 trincadas"), anItem(withNote.id)))

        assertThat(counts.observeSummaries().first()).containsExactly(
            CountSummary(withNote.id, bruno.id, bruno.username, withNote.countedAt, itemCount = 3, hasNotes = true),
            CountSummary(plain.id, bruno.id, bruno.username, plain.countedAt, itemCount = 1, hasNotes = false),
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
    fun theHistoryKeepsTheCountsOfInactiveUsersAndOfUnknownOnes() = runTest {
        val inactive = UserEntity(UUID.randomUUID(), "carla", active = false)
        database.userDao().upsert(inactive)
        val known = aCount(countedAt = EDITED_AT.plusSeconds(60), authorId = inactive.id)
        val unknown = aCount()
        listOf(known, unknown).forEach { counts.insert(it, listOf(anItem(it.id))) }

        assertThat(counts.observeSummaries().first().map { it.authorName }).containsExactly("carla", null)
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
            CountLine(water.id, water, quantity = 0, note = "2 trincadas"),
            CountLine(juice.id, juice, quantity = 12, note = null),
            CountLine(unknown.productId, product = null, quantity = 1, note = null),
        )
    }

    /** The list of the reports (#135). Of the refused edits, only this phone knows, and they changed nothing. */
    @Test
    fun theHistorySaysTheStartAndMarksTheEditedReports() = runTest {
        val old = aCount(countedAt = EDITED_AT.minusSeconds(120))
        val refused = aCount(countedAt = EDITED_AT.minusSeconds(60))
        val edited = aCount().copy(startedAt = EDITED_AT.minusSeconds(1800))
        listOf(old, refused, edited).forEach { counts.insert(it, listOf(anItem(it.id))) }
        val refusedEdit = anEdit(refused.id, UUID.randomUUID())
        listOf(refusedEdit, anEdit(edited.id, UUID.randomUUID())).forEach { counts.insertEdit(it) }
        database.outboxDao().insert(anOutboxEntry(entityId = refusedEdit.id).copy(entityType = OutboxEntityType.COUNT_EDIT))
        database.outboxDao().reject(1, "UNKNOWN_COUNT")

        val summaries = counts.observeSummaries().first()

        assertThat(summaries.map { it.startedAt }).containsExactly(edited.startedAt, null, null)
        assertThat(summaries.map { it.edited }).containsExactly(true, false, false)
    }

    /** Of two edits made at the same time, the first is the one that gives the units (CurrentUnits). */
    @Test
    fun theEditsOfACountAreItsOwnNewestFirstWithTheirNamesAndTheirPlaceInTheQueue() = runTest {
        val juice = aProduct(aSupplier().id, name = "Suco de uva", deletedAt = EDITED_AT)
        val bruno = UserEntity(UUID.randomUUID(), "bruno", active = true)
        database.productDao().upsert(juice)
        database.userDao().upsert(bruno)
        val count = aCount()
        // As signed numbers, the order of these two ids is the other one.
        val lower = anEdit(count.id, juice.id, newQuantity = 9, authorId = bruno.id, id = UUID(1, 1))
        val greater = anEdit(count.id, juice.id, newQuantity = 12, authorId = bruno.id, id = UUID(-1, 1))
        val newest = anEdit(count.id, UUID.randomUUID(), newQuantity = 0, oldQuantity = null, editedAt = EDITED_AT.plusSeconds(90))
        listOf(lower, newest, greater, anEdit(aCount().id, juice.id)).forEach { counts.insertEdit(it) }
        listOf(lower, newest).forEach {
            database.outboxDao().insert(anOutboxEntry(entityId = it.id).copy(entityType = OutboxEntityType.COUNT_EDIT))
        }
        database.outboxDao().reject(2, "UNKNOWN_PRODUCT")

        assertThat(counts.observeEdits(count.id).first()).containsExactly(
            EditSummary(
                newest.id, null, newest.authorId, null, null, 0, newest.editedAt, OutboxStatus.REJECTED, "UNKNOWN_PRODUCT",
            ),
            EditSummary(greater.id, "Suco de uva", bruno.id, "bruno", 7, 12, greater.editedAt, null, null),
            EditSummary(lower.id, "Suco de uva", bruno.id, "bruno", 7, 9, lower.editedAt, OutboxStatus.PENDING, null),
        )
    }

    // The edits of a count (#133). The rule is in CurrentUnitsTest; here, that every reader follows it.

    @Test
    fun anEditedProductShowsTheUnitsOfItsNewestEditEverywhere() = runTest {
        val juice = aProduct(aSupplier().id, name = "Suco de uva")
        val water = aProduct(aSupplier().id, name = "Água com gás")
        listOf(juice, water).forEach { database.productDao().upsert(it) }
        val count = aCount()
        val other = aCount(countedAt = EDITED_AT.minusSeconds(60))
        counts.insert(count, listOf(anItem(count.id, juice.id, quantity = 7, note = "2 trincadas"), anItem(count.id, water.id, quantity = 3)))
        counts.insert(other, listOf(anItem(other.id, juice.id, quantity = 5)))

        // The newest first: a pull can bring the edits of two phones in any order.
        counts.insertEdit(anEdit(count.id, juice.id, newQuantity = 0, editedAt = EDITED_AT.plusSeconds(90)))
        counts.insertEdit(anEdit(count.id, juice.id, newQuantity = 40, editedAt = EDITED_AT.plusSeconds(30)))
        counts.insertEdit(anEdit(other.id, juice.id, newQuantity = 50, editedAt = EDITED_AT.plusSeconds(120)))

        assertThat(counts.observeLines(count.id).first()).containsExactly(
            CountLine(water.id, water, quantity = 3, note = null),
            CountLine(juice.id, juice, quantity = 0, note = "2 trincadas"),
        )
        assertThat(counts.observeLastCounts().first()).containsExactlyInAnyOrder(
            LastCount(juice.id, quantity = 0, countedAt = count.countedAt),
            LastCount(water.id, quantity = 3, countedAt = count.countedAt),
        )
        assertThat(counts.observeAll().first().first().items.map { it.quantity }).containsExactlyInAnyOrder(7, 3)
    }

    @Test
    fun aProductAddedByAnEditIsPartOfTheCount() = runTest {
        val juice = aProduct(aSupplier().id, name = "Suco de uva")
        val water = aProduct(aSupplier().id, name = "Água com gás")
        listOf(juice, water).forEach { database.productDao().upsert(it) }
        val older = aCount(countedAt = EDITED_AT.minusSeconds(60))
        val count = aCount()
        counts.insert(older, listOf(anItem(older.id, water.id, quantity = 1)))
        counts.insert(count, listOf(anItem(count.id, juice.id, quantity = 7)))

        counts.insertEdit(anEdit(count.id, water.id, newQuantity = 4, oldQuantity = null, editedAt = EDITED_AT.plusSeconds(1)))
        counts.insertEdit(anEdit(count.id, water.id, newQuantity = 5, oldQuantity = 4, editedAt = EDITED_AT.plusSeconds(2)))

        assertThat(counts.observeLines(count.id).first()).containsExactly(
            CountLine(water.id, water, quantity = 5, note = null),
            CountLine(juice.id, juice, quantity = 7, note = null),
        )
        assertThat(counts.observeSummary(count.id).first()?.itemCount).isEqualTo(2)
        assertThat(counts.observeLastCounts().first()).containsExactlyInAnyOrder(
            LastCount(juice.id, quantity = 7, countedAt = count.countedAt),
            LastCount(water.id, quantity = 5, countedAt = count.countedAt),
        )
    }

    /** No other phone has them, so this one goes back to the units before them. */
    @Test
    fun theEditsThatTheServerRefusedCountNowhere() = runTest {
        val juice = aProduct(aSupplier().id, name = "Suco de uva")
        val water = aProduct(aSupplier().id, name = "Água com gás")
        listOf(juice, water).forEach { database.productDao().upsert(it) }
        val older = aCount(countedAt = EDITED_AT.minusSeconds(60))
        val count = aCount()
        counts.insert(older, listOf(anItem(older.id, water.id, quantity = 1)))
        counts.insert(count, listOf(anItem(count.id, juice.id, quantity = 7)))
        val changed = anEdit(count.id, juice.id, newQuantity = 12)
        val added = anEdit(count.id, water.id, newQuantity = 4, oldQuantity = null)
        listOf(changed, added).forEach {
            counts.insertEdit(it)
            database.outboxDao().insert(anOutboxEntry(entityId = it.id).copy(entityType = OutboxEntityType.COUNT_EDIT))
        }

        counts.observeLines(count.id).test {
            assertThat(awaitItem().map { it.quantity }).containsExactly(4, 12)

            database.outboxDao().reject(1, "UNKNOWN_COUNT")
            assertThat(awaitItem().map { it.quantity }).containsExactly(4, 7)

            database.outboxDao().reject(2, "UNKNOWN_COUNT")
            assertThat(awaitItem().map { it.quantity }).containsExactly(7)
        }
        assertThat(counts.observeSummary(count.id).first()?.itemCount).isEqualTo(1)
        assertThat(counts.observeLastCounts().first()).containsExactlyInAnyOrder(
            LastCount(juice.id, quantity = 7, countedAt = count.countedAt),
            LastCount(water.id, quantity = 1, countedAt = older.countedAt),
        )
    }
}
