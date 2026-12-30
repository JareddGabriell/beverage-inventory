package app.beverageinventory.data.local

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.testing.MovableClock
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.util.UUID
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The draft of a count and its end as a report (#134), on an in-memory Room database. */
@RunWith(AndroidJUnit4::class)
class CountDraftRepositoryTest {

    private val database = inMemoryDatabase()
    private val clock = MovableClock(EDITED_AT)
    private val drafts = draftsOf(database)

    private val ana = UUID.randomUUID()
    private val bia = UUID.randomUUID()
    private val juice = aProduct(UUID.randomUUID(), name = "Suco de uva")
    private val water = aProduct(UUID.randomUUID(), name = "Água com gás")

    @Before
    fun storeTheProducts() = runBlocking { listOf(juice, water).forEach { database.productDao().upsert(it) } }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun theFirstValueStartsADraftThatKeepsWhatIsTypedAndIsNotQueued() = runTest {
        drafts.save(typed(ana, juice, "1,5", note = "1 trincada"))
        clock.now = EDITED_AT.plusSeconds(600)
        drafts.save(typed(ana, water, "3"))

        val draft = drafts.observe(ana).first()
        assertThat(draft?.draft).isEqualTo(CountDraftEntity(ana, startedAt = EDITED_AT))
        assertThat(draft?.items.orEmpty()).containsExactlyInAnyOrder(
            typed(ana, juice, "1,5", note = "1 trincada"),
            typed(ana, water, "3"),
        )
        assertThat(database.outboxDao().pending()).isEmpty()
    }

    @Test
    fun aValueIsTypedAgainOrEmptied() = runTest {
        drafts.save(typed(ana, juice, "7"))
        drafts.save(typed(ana, water, "3"))

        drafts.save(typed(ana, juice, "8"))
        drafts.save(typed(ana, water, ""))

        assertThat(drafts.observe(ana).first()?.items.orEmpty()).containsExactly(typed(ana, juice, "8"))
    }

    /** Otherwise a digit typed by mistake on Monday would be the start of the count of Wednesday. */
    @Test
    fun aDraftWithNothingLeftEndsAndTheNextValueStartsAnother() = runTest {
        drafts.save(typed(ana, juice, "7"))
        drafts.save(typed(ana, juice, "", note = ""))
        assertThat(drafts.observe(ana).first()).isNull()

        clock.now = EDITED_AT.plusSeconds(600)
        drafts.save(typed(ana, juice, "", note = "1 trincada"))

        assertThat(drafts.observe(ana).first()?.draft?.startedAt).isEqualTo(EDITED_AT.plusSeconds(600))
    }

    /** What was typed left with the product, so nothing of that draft is left. */
    @Test
    fun aDraftOfDeletedProductsOnlyIsOverToo() = runTest {
        drafts.save(typed(ana, juice, "7"))
        database.productDao().upsert(juice.copy(deletedAt = EDITED_AT))

        clock.now = EDITED_AT.plusSeconds(600)
        drafts.save(typed(ana, water, "3"))

        val draft = drafts.observe(ana).first()
        assertThat(draft?.draft?.startedAt).isEqualTo(EDITED_AT.plusSeconds(600))
        assertThat(draft?.items.orEmpty()).containsExactly(typed(ana, water, "3"))
    }

    /** Each letter is one write, and the screen does not wait for it. */
    @Test
    fun whatIsTypedFastIsStoredInItsOrder() = runTest {
        coroutineScope { repeat(50) { launch { drafts.save(typed(ana, juice, "$it")) } } }

        assertThat(drafts.observe(ana).first()?.items.orEmpty()).containsExactly(typed(ana, juice, "49"))
    }

    @Test
    fun finalizingMakesTheReportQueuesItAndEndsTheDraft() = runTest {
        drafts.save(typed(ana, juice, "7"))
        clock.now = EDITED_AT.plusSeconds(900)
        val id = UUID.randomUUID()
        val item = anItem(id, juice.id, quantity = 7)

        assertThat(drafts.finalize(id, ana, listOf(item))).isTrue()

        val report = database.countDao().observeAll().first().single()
        assertThat(report.count)
            .isEqualTo(StockCountEntity(id, ana, countedAt = EDITED_AT.plusSeconds(900), startedAt = EDITED_AT))
        assertThat(report.items).containsExactly(item)
        assertThat(database.outboxDao().pending().map { it.entityType to it.entityId })
            .containsExactly(OutboxEntityType.COUNT to id)
        assertThat(drafts.observe(ana).first()).isNull()
    }

    /** The server refuses a start after the end, and the report would never leave this phone. */
    @Test
    fun theStartIsNeverAfterTheEndWhenTheClockMovedBack() = runTest {
        drafts.save(typed(ana, juice, "7"))
        clock.now = EDITED_AT.minusSeconds(3600)
        val id = UUID.randomUUID()

        drafts.finalize(id, ana, listOf(anItem(id, juice.id)))

        val count = database.countDao().observeAll().first().single().count
        assertThat(count.startedAt to count.countedAt)
            .isEqualTo(EDITED_AT.minusSeconds(3600) to EDITED_AT.minusSeconds(3600))
    }

    /** One transaction: a product counted twice cannot be stored, and here it stands for any end in the middle. */
    @Test
    fun aReportThatCannotBeStoredLeavesTheDraftAsItWas() = runTest {
        drafts.save(typed(ana, juice, "7"))
        val id = UUID.randomUUID()

        assertFailure { drafts.finalize(id, ana, listOf(anItem(id, juice.id), anItem(id, juice.id))) }
            .isInstanceOf<SQLiteConstraintException>()

        assertThat(drafts.observe(ana).first()?.items.orEmpty()).containsExactly(typed(ana, juice, "7"))
        assertThat(database.countDao().observeAll().first()).isEmpty()
        assertThat(database.outboxDao().pending()).isEmpty()
    }

    @Test
    fun aDraftIsFinalizedOnce() = runTest {
        drafts.save(typed(ana, juice, "7"))
        val first = UUID.randomUUID()
        val second = UUID.randomUUID()
        drafts.finalize(first, ana, listOf(anItem(first, juice.id)))

        assertThat(drafts.finalize(second, ana, listOf(anItem(second, juice.id)))).isFalse()

        assertThat(database.countDao().observeAll().first().map { it.count.id }).containsExactly(first)
    }

    @Test
    fun twoPeopleOnOnePhoneHaveADraftEach() = runTest {
        drafts.save(typed(ana, juice, "7"))
        clock.now = EDITED_AT.plusSeconds(600)
        drafts.save(typed(bia, juice, "9"))
        assertThat(drafts.observe(ana).first()?.items.orEmpty()).containsExactly(typed(ana, juice, "7"))

        val id = UUID.randomUUID()
        drafts.finalize(id, ana, listOf(anItem(id, juice.id)))

        assertThat(drafts.observe(ana).first()).isNull()
        val other = drafts.observe(bia).first()
        assertThat(other?.draft?.startedAt).isEqualTo(EDITED_AT.plusSeconds(600))
        assertThat(other?.items.orEmpty()).containsExactly(typed(bia, juice, "9"))
    }

    @Test
    fun discardingEndsOnlyTheDraftOfItsAuthor() = runTest {
        drafts.save(typed(ana, juice, "7"))
        drafts.save(typed(bia, juice, "9"))

        drafts.discard(ana)

        assertThat(drafts.observe(ana).first()).isNull()
        assertThat(drafts.observe(bia).first()).isNotNull()
        assertThat(database.countDao().observeAll().first()).isEmpty()
    }

    /** As after the end of the process, a restart of the phone or an update of the app. */
    @Test
    fun theDraftSurvivesClosingAndReopeningTheDatabase() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        DatabaseModule.database(context).run {
            productDao().upsert(juice)
            draftsOf(this).save(typed(ana, juice, "1,5"))
            close()
        }

        val reopened = DatabaseModule.database(context)
        try {
            val draft = reopened.countDraftDao().observe(ana).first()
            assertThat(draft?.draft?.startedAt).isEqualTo(EDITED_AT)
            assertThat(draft?.items.orEmpty()).containsExactly(typed(ana, juice, "1,5"))
        } finally {
            reopened.close()
        }
    }

    private fun typed(authorId: UUID, product: ProductEntity, units: String, note: String? = null) =
        CountDraftItemEntity(authorId, product.id, units, note)

    private fun draftsOf(database: AppDatabase) =
        CountDraftRepository(database, CountRepository(database, OutboxWriter(database, clock), NetworkModule.json()), clock)
}
