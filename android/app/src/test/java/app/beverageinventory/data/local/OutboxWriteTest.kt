package app.beverageinventory.data.local

import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.network.NetworkModule
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNull
import assertk.assertions.isTrue
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The repositories write an entity and its outbox entry in one transaction,
 * on an in-memory Room database (Robolectric).
 */
@RunWith(AndroidJUnit4::class)
class OutboxWriteTest {

    private val savedAt = Instant.parse("2026-03-14T15:30:00Z")
    private val clock = Clock.fixed(savedAt, ZoneOffset.UTC)
    private val database = inMemoryDatabase()
    private val outbox = OutboxWriter(database, clock)
    private val json = NetworkModule.json()
    private val catalog = CatalogRepository(database, outbox, json)
    private val counts = CountRepository(database, outbox, json)
    private val orders = OrderRepository(database, outbox, json)
    private val settings = RestaurantSettingsRepository(database, outbox, json)

    private val supplierId = UUID.fromString("6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01")
    private val productId = UUID.fromString("b2d4e6f8-3a5c-4e7a-8c9e-1f3b5d7a9c02")
    private val countId = UUID.fromString("0b6f6c1e-4a52-4a8e-9a0c-6d1f1f7c2a03")
    private val itemId = UUID.fromString("3c9d8e7f-5b1a-4c2d-8e3f-7a6b5c4d3e04")
    private val userId = UUID.fromString("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c05")

    @After
    fun closeDatabase() = database.close()

    @Test
    fun savingASupplierQueuesItWithItsAuthorAndTime() = runTest {
        val supplier = aSupplier(id = supplierId, name = "Aurora")

        catalog.saveSupplier(supplier, authorId = userId)

        assertThat(database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertQueued(
            OutboxEntityType.SUPPLIER,
            supplierId,
            """
            {
              "id": "6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01",
              "name": "Aurora",
              "whatsapp": "5500900000000",
              "notes": "Entrega às terças",
              "updatedAt": "2026-03-14T12:00:00Z",
              "deletedAt": null
            }
            """,
        )
    }

    @Test
    fun savingAProductQueuesItWithItsAuthorAndTime() = runTest {
        val product = aProduct(supplierId, id = productId, name = "Suco de uva")

        catalog.saveProduct(product, authorId = userId)

        assertThat(database.productDao().observeBySupplier(supplierId).first()).containsExactly(product)
        assertQueued(
            OutboxEntityType.PRODUCT,
            productId,
            """
            {
              "id": "b2d4e6f8-3a5c-4e7a-8c9e-1f3b5d7a9c02",
              "supplierId": "6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01",
              "name": "Suco de uva",
              "description": "Garrafa de 1 litro",
              "packageType": "BUNDLE",
              "unitsPerPackage": 6,
              "updatedAt": "2026-03-14T12:00:00Z",
              "deletedAt": null
            }
            """,
        )
    }

    @Test
    fun savingACountQueuesItInOneEntryWithItsItems() = runTest {
        val count = StockCountEntity(id = countId, authorId = userId, countedAt = EDITED_AT)
        val item = anItem(countId, productId = productId, quantity = 7, note = "1 trincada", id = itemId)

        counts.saveCount(count, listOf(item))

        assertThat(database.countDao().observeAll().first()).containsExactly(CountWithItems(count, listOf(item)))
        assertQueued(
            OutboxEntityType.COUNT,
            countId,
            """
            {
              "id": "0b6f6c1e-4a52-4a8e-9a0c-6d1f1f7c2a03",
              "authorId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c05",
              "countedAt": "2026-03-14T12:00:00Z",
              "items": [
                {
                  "id": "3c9d8e7f-5b1a-4c2d-8e3f-7a6b5c4d3e04",
                  "productId": "b2d4e6f8-3a5c-4e7a-8c9e-1f3b5d7a9c02",
                  "quantity": 7,
                  "note": "1 trincada"
                }
              ]
            }
            """,
        )
    }

    // The reports (#133).

    @Test
    fun theStartOfACountIsQueuedWithIt() = runTest {
        val count = aCount().copy(startedAt = EDITED_AT.minusSeconds(900))

        counts.saveCount(count, listOf(anItem(count.id)))

        assertThat(queuedField("startedAt")).isEqualTo("2026-03-14T11:45:00Z")
    }

    @Test
    fun savingAnEditOfACountQueuesItWithTheOldAndTheNewUnits() = runTest {
        val edit = anEdit(countId, productId, newQuantity = 12, oldQuantity = null, editedAt = EDITED_AT, authorId = userId, id = itemId)

        counts.saveEdit(edit)

        assertThat(database.countDao().newestEditAt(countId, productId)).isEqualTo(EDITED_AT)
        assertQueued(
            OutboxEntityType.COUNT_EDIT,
            itemId,
            """
            {
              "id": "3c9d8e7f-5b1a-4c2d-8e3f-7a6b5c4d3e04",
              "countId": "0b6f6c1e-4a52-4a8e-9a0c-6d1f1f7c2a03",
              "productId": "b2d4e6f8-3a5c-4e7a-8c9e-1f3b5d7a9c02",
              "authorId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c05",
              "oldQuantity": null,
              "newQuantity": 12,
              "editedAt": "2026-03-14T12:00:00Z"
            }
            """,
        )
    }

    /** Its author expects to see it, also after the clock of the phone moved back. Another product has its own times. */
    @Test
    fun anEditIsNewerThanTheOnesBeforeItWhateverTheClockSays() = runTest {
        counts.saveEdit(anEdit(countId, productId, newQuantity = 1, editedAt = EDITED_AT))
        counts.saveEdit(anEdit(countId, productId, newQuantity = 2, editedAt = EDITED_AT.minusSeconds(60)))
        counts.saveEdit(anEdit(countId, UUID.randomUUID(), newQuantity = 3, editedAt = EDITED_AT.minusSeconds(60)))

        assertThat(database.countDao().newestEditAt(countId, productId)).isEqualTo(EDITED_AT.plusMillis(1))
        assertThat(queuedTimes("editedAt"))
            .containsExactly("2026-03-14T12:00:00Z", "2026-03-14T12:00:00.001Z", "2026-03-14T11:59:00Z")
    }

    /**
     * The clock was a day ahead, and the server refused the edit for it. After
     * the clock is right again, the next edit must not take that time over.
     */
    @Test
    fun anEditTakesNothingFromOneThatTheServerRefused() = runTest {
        counts.saveEdit(anEdit(countId, productId, newQuantity = 1, editedAt = EDITED_AT.plusSeconds(86_400)))
        database.outboxDao().reject(database.outboxDao().pending().single().id, "EDITED_AT_IN_FUTURE")

        counts.saveEdit(anEdit(countId, productId, newQuantity = 2, editedAt = EDITED_AT))

        assertThat(queuedTimes("editedAt")).containsExactly("2026-03-14T12:00:00Z")
    }

    @Test
    fun savingAnOrderQueuesItInOneEntryWithItsProductsAndItsMessage() = runTest {
        val order = SupplierOrderEntity(itemId, countId, supplierId, userId, EDITED_AT, message = "Olá!\nObrigado!")
        val item = anOrderItem(itemId, productId, packages = 2)

        orders.saveOrder(order, listOf(item))

        assertThat(database.supplierOrderDao().observeOfCount(countId).first()).containsExactly(OrderWithItems(order, listOf(item)))
        assertQueued(
            OutboxEntityType.ORDER,
            itemId,
            """
            {
              "id": "3c9d8e7f-5b1a-4c2d-8e3f-7a6b5c4d3e04",
              "countId": "0b6f6c1e-4a52-4a8e-9a0c-6d1f1f7c2a03",
              "supplierId": "6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01",
              "authorId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c05",
              "orderedAt": "2026-03-14T12:00:00Z",
              "message": "Olá!\nObrigado!",
              "items": [
                {
                  "productId": "b2d4e6f8-3a5c-4e7a-8c9e-1f3b5d7a9c02",
                  "packages": 2,
                  "packageType": "BUNDLE",
                  "unitsPerPackage": 6
                }
              ]
            }
            """,
        )
    }

    @Test
    fun savingTheSettingsQueuesThemWithTheirFixedId() = runTest {
        settings.save("Olá!", EDITED_AT, authorId = userId)

        assertThat(settings.observe().first()).isEqualTo(RestaurantSettingsEntity("Olá!", EDITED_AT))
        assertQueued(
            OutboxEntityType.SETTINGS,
            RestaurantSettingsEntity.ID,
            """
            {
              "id": "3f0d5d1c-6c1e-4b7a-9a52-7a1f0c9e2b64",
              "orderHeader": "Olá!",
              "updatedAt": "2026-03-14T12:00:00Z"
            }
            """,
        )
    }

    /** Last-write-wins, as in the catalog. */
    @Test
    fun aChangeOfTheSettingsIsNewerThanTheStoredOneWhateverTheClockSays() = runTest {
        settings.save("Olá!", EDITED_AT, authorId = userId)
        settings.save("Bom dia!", EDITED_AT.minusSeconds(60), authorId = userId)

        assertThat(settings.observe().first()).isEqualTo(RestaurantSettingsEntity("Bom dia!", EDITED_AT.plusMillis(1)))
        assertThat(queuedTimes("updatedAt")).containsExactly("2026-03-14T12:00:00Z", "2026-03-14T12:00:00.001Z")
    }

    @Test
    fun editsOrdersAndSettingsAreNotSavedWhenTheirOutboxEntryFails() = runTest {
        breakTheOutbox()

        assertFailure { counts.saveEdit(anEdit(countId, productId)) }.isInstanceOf<SQLiteException>()
        assertFailure { orders.saveOrder(anOrder(countId), emptyList()) }.isInstanceOf<SQLiteException>()
        assertFailure { settings.save("Olá!", EDITED_AT, userId) }.isInstanceOf<SQLiteException>()

        assertThat(database.countDao().newestEditAt(countId, productId)).isNull()
        assertThat(database.supplierOrderDao().observeOfCount(countId).first()).isEmpty()
        assertThat(settings.observe().first()).isNull()
    }

    /** What a log line or a crash report would carry (security.md). */
    @Test
    fun noToStringCarriesTheMessageOfAnOrderNorItsHeader() = runTest {
        val order = anOrder(countId).copy(message = "SECRET")
        orders.saveOrder(order, emptyList())
        settings.save("SECRET", EDITED_AT, userId)

        val texts = listOf(
            order,
            order.toPayload(emptyList()),
            database.supplierOrderDao().observeOfCount(countId).first(),
            settings.observe().first(),
            RestaurantSettingsEntity("SECRET", EDITED_AT).toPayload(),
            database.outboxDao().pending(),
        ).map { it.toString() }

        assertThat(texts.filter { "SECRET" in it }).isEmpty()
    }

    /** A delete is an edit that sets deletedAt, and it has to reach the server too. */
    @Test
    fun deletingASupplierQueuesTheDelete() = runTest {
        catalog.saveSupplier(aSupplier(deletedAt = EDITED_AT), authorId = userId)

        assertThat(queuedField("deletedAt")).isEqualTo("2026-03-14T12:00:00Z")
    }

    /**
     * Last-write-wins compares the time in the row with the one the server got
     * from the payload, so both must have the same precision.
     */
    @Test
    fun theQueuedTimeIsTheStoredTime() = runTest {
        catalog.saveSupplier(
            aSupplier(updatedAt = Instant.parse("2026-03-14T12:00:00.123456789Z")),
            authorId = userId,
        )

        val stored = database.supplierDao().observeAll().first().single().updatedAt
        assertThat(stored).isEqualTo(Instant.parse("2026-03-14T12:00:00.123Z"))
        assertThat(queuedField("updatedAt")).isEqualTo(stored.toString())
    }

    @Test
    fun aSupplierIsNotSavedWhenItsOutboxEntryFails() = runTest {
        val before = aSupplier(id = supplierId, name = "Aurora")
        database.supplierDao().upsert(before)
        breakTheOutbox()

        assertFailure { catalog.saveSupplier(before.copy(name = "Boreal"), authorId = userId) }
            .isInstanceOf<SQLiteException>()

        assertThat(database.supplierDao().observeAll().first()).containsExactly(before)
    }

    @Test
    fun aProductIsNotSavedWhenItsOutboxEntryFails() = runTest {
        breakTheOutbox()

        assertFailure { catalog.saveProduct(aProduct(supplierId), authorId = userId) }
            .isInstanceOf<SQLiteException>()

        assertThat(database.productDao().observeBySupplier(supplierId).first()).isEmpty()
    }

    @Test
    fun aCountIsNotSavedWhenItsOutboxEntryFails() = runTest {
        val count = aCount()
        breakTheOutbox()

        assertFailure { counts.saveCount(count, listOf(anItem(count.id))) }
            .isInstanceOf<SQLiteException>()

        assertThat(database.countDao().observeAll().first()).isEmpty()
    }

    /** The other way around: nothing is queued for a change that was not stored. */
    @Test
    fun aCountThatCannotBeStoredIsNotQueued() = runTest {
        val count = aCount()
        val items = listOf(anItem(count.id, quantity = 7))
        counts.saveCount(count, items)
        val queued = database.outboxDao().pending()

        assertFailure { counts.saveCount(count, listOf(anItem(count.id, quantity = 8))) }
            .isInstanceOf<SQLiteException>()

        assertThat(database.outboxDao().pending()).isEqualTo(queued)
        assertThat(database.countDao().observeAll().first()).containsExactly(CountWithItems(count, items))
    }

    /** The products go first, and an entry for each row that changed: the one already deleted is not touched. */
    @Test
    fun deletingASupplierDeletesItsProductsAndQueuesEachDelete() = runTest {
        val deletedAt = Instant.parse("2026-03-14T15:00:00Z")
        val supplier = aSupplier(id = supplierId)
        val juice = aProduct(supplierId, name = "Suco de uva")
        val water = aProduct(supplierId, name = "Água com gás")
        val alreadyDeleted = aProduct(supplierId, name = "Chá gelado", deletedAt = EDITED_AT)
        val ofAnother = aProduct(UUID.randomUUID(), name = "Suco de caju")
        database.supplierDao().upsert(supplier)
        listOf(juice, water, alreadyDeleted, ofAnother).forEach { database.productDao().upsert(it) }

        catalog.deleteSupplier(supplierId, deletedAt, authorId = userId)

        assertThat(database.supplierDao().observeAll().first()).isEmpty()
        assertThat(database.productDao().observeBySupplier(supplierId).first()).isEmpty()
        assertThat(database.productDao().observeBySupplier(ofAnother.supplierId).first()).containsExactly(ofAnother)
        val queued = database.outboxDao().pending()
        assertThat(queued.map { it.entityType to it.entityId }).containsExactly(
            OutboxEntityType.PRODUCT to water.id,
            OutboxEntityType.PRODUCT to juice.id,
            OutboxEntityType.SUPPLIER to supplierId,
        )
        for (entry in queued) {
            val payload = Json.parseToJsonElement(entry.payload).jsonObject
            assertThat(payload.getValue("deletedAt").jsonPrimitive.content).isEqualTo(deletedAt.toString())
            assertThat(payload.getValue("updatedAt").jsonPrimitive.content).isEqualTo(deletedAt.toString())
            assertThat(entry.authorId).isEqualTo(userId)
        }
    }

    /** The supplier is the last write, so everything before it has to be undone. */
    @Test
    fun nothingIsDeletedWhenTheEntryOfTheSupplierFails() = runTest {
        val supplier = aSupplier(id = supplierId)
        val product = aProduct(supplierId)
        database.supplierDao().upsert(supplier)
        database.productDao().upsert(product)
        breakTheOutbox(condition = "WHEN NEW.entity_type = 'SUPPLIER'")

        assertFailure { catalog.deleteSupplier(supplierId, deletedAt = savedAt, authorId = userId) }
            .isInstanceOf<SQLiteException>()

        assertThat(database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(database.productDao().observeBySupplier(supplierId).first()).containsExactly(product)
        assertThat(database.outboxDao().pending()).isEmpty()
    }

    /** A soft delete: the row stays for the other phones, and so do the counts and the supplier. */
    @Test
    fun deletingAProductQueuesItsDeleteAndKeepsItsCounts() = runTest {
        val deletedAt = Instant.parse("2026-03-14T15:00:00Z")
        val supplier = aSupplier(id = supplierId)
        val juice = aProduct(supplierId, id = productId, name = "Suco de uva")
        val water = aProduct(supplierId, name = "Água com gás")
        val count = StockCountEntity(id = countId, authorId = userId, countedAt = EDITED_AT)
        val item = anItem(countId, productId = productId)
        database.supplierDao().upsert(supplier)
        listOf(juice, water).forEach { database.productDao().upsert(it) }
        database.countDao().insert(count, listOf(item))

        catalog.deleteProduct(productId, deletedAt, authorId = userId)

        assertThat(database.productDao().observeBySupplier(supplierId).first()).containsExactly(water)
        assertThat(database.productDao().isDeleted(productId)).isTrue()
        assertThat(database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(database.countDao().observeAll().first()).containsExactly(CountWithItems(count, listOf(item)))
        val entry = database.outboxDao().pending().single()
        assertThat(entry.entityType to entry.entityId).isEqualTo(OutboxEntityType.PRODUCT to productId)
        assertThat(entry.authorId).isEqualTo(userId)
        assertThat(queuedField("deletedAt")).isEqualTo(deletedAt.toString())
        assertThat(queuedField("updatedAt")).isEqualTo(deletedAt.toString())
    }

    @Test
    fun deletingADeletedProductQueuesNothing() = runTest {
        database.productDao().upsert(aProduct(supplierId, id = productId, deletedAt = EDITED_AT))

        catalog.deleteProduct(productId, deletedAt = savedAt, authorId = userId)

        assertThat(database.outboxDao().pending()).isEmpty()
    }

    /** A second tap, or a delete that another phone already made. */
    @Test
    fun deletingADeletedSupplierQueuesNothing() = runTest {
        database.supplierDao().upsert(aSupplier(id = supplierId, deletedAt = EDITED_AT))

        catalog.deleteSupplier(supplierId, deletedAt = savedAt, authorId = userId)

        assertThat(database.outboxDao().pending()).isEmpty()
    }

    /**
     * The server ignores an edit that is not newer than its version
     * (last-write-wins), and the clock of the phone can move back between two
     * edits, or not move at all.
     */
    @Test
    fun eachEditOfASupplierIsNewerThanTheOneBeforeWhateverTheClockSays() = runTest {
        val stored = aSupplier(id = supplierId, updatedAt = EDITED_AT)
        database.supplierDao().upsert(stored)

        catalog.saveSupplier(stored.copy(name = "Boreal", updatedAt = EDITED_AT.minusSeconds(60)), authorId = userId)
        catalog.saveSupplier(stored.copy(name = "Aurora", updatedAt = EDITED_AT), authorId = userId)

        assertThat(database.supplierDao().observeAll().first())
            .containsExactly(stored.copy(name = "Aurora", updatedAt = EDITED_AT.plusMillis(2)))
        assertThat(queuedTimes("updatedAt"))
            .containsExactly("2026-03-14T12:00:00.001Z", "2026-03-14T12:00:00.002Z")
    }

    @Test
    fun anEditOfAProductIsNewerThanTheStoredOneWhateverTheClockSays() = runTest {
        val stored = aProduct(supplierId, id = productId)
        database.productDao().upsert(stored)

        catalog.saveProduct(stored.copy(unitsPerPackage = 12, updatedAt = stored.updatedAt.minusSeconds(60)), authorId = userId)

        assertThat(database.productDao().observeBySupplier(supplierId).first())
            .containsExactly(stored.copy(unitsPerPackage = 12, updatedAt = stored.updatedAt.plusMillis(1)))
        assertThat(queuedTimes("updatedAt")).containsExactly(stored.updatedAt.plusMillis(1).toString())
    }

    /** Each row against its own version. The time of the delete itself is the one of the clock. */
    @Test
    fun aDeleteIsNewerThanTheStoredVersionsWhateverTheClockSays() = runTest {
        val deletedAt = EDITED_AT.minusSeconds(60)
        database.supplierDao().upsert(aSupplier(id = supplierId, updatedAt = EDITED_AT))
        database.productDao().upsert(aProduct(supplierId).copy(updatedAt = EDITED_AT.plusSeconds(1)))

        catalog.deleteSupplier(supplierId, deletedAt, authorId = userId)

        assertThat(database.outboxDao().pending().map { it.entityType })
            .containsExactly(OutboxEntityType.PRODUCT, OutboxEntityType.SUPPLIER)
        assertThat(queuedTimes("updatedAt"))
            .containsExactly("2026-03-14T12:00:01.001Z", "2026-03-14T12:00:00.001Z")
        assertThat(queuedTimes("deletedAt")).containsExactly("2026-03-14T11:59:00Z", "2026-03-14T11:59:00Z")
    }

    /** The delete of another phone arrived by the pull while the editor was open here (#64). */
    @Test
    fun savingASupplierDeletedMeanwhileDoesNotBringItBack() = runTest {
        val deleted = aSupplier(id = supplierId, deletedAt = EDITED_AT)
        database.supplierDao().upsert(deleted)

        val result = catalog.saveSupplier(deleted.copy(name = "Boreal", updatedAt = savedAt, deletedAt = null), userId)

        assertThat(database.supplierDao().observeAll().first()).isEmpty()
        assertThat(database.outboxDao().pending()).isEmpty()
        assertThat(result).isEqualTo(CatalogSave.SupplierDeleted)
    }

    @Test
    fun savingAProductDeletedMeanwhileDoesNotBringItBack() = runTest {
        val deleted = aProduct(supplierId, id = productId, deletedAt = EDITED_AT)
        database.supplierDao().upsert(aSupplier(id = supplierId))
        database.productDao().upsert(deleted)

        val result = catalog.saveProduct(deleted.copy(unitsPerPackage = 12, updatedAt = savedAt, deletedAt = null), userId)

        assertThat(database.productDao().observeBySupplier(supplierId).first()).isEmpty()
        assertThat(database.outboxDao().pending()).isEmpty()
        assertThat(result).isEqualTo(CatalogSave.ProductDeleted)
    }

    /** The server refuses a product under a deleted supplier, so it would stay in the queue. */
    @Test
    fun aNewProductOfADeletedSupplierIsNotSaved() = runTest {
        database.supplierDao().upsert(aSupplier(id = supplierId, deletedAt = EDITED_AT))

        val result = catalog.saveProduct(aProduct(supplierId), userId)

        assertThat(database.productDao().observeBySupplier(supplierId).first()).isEmpty()
        assertThat(database.outboxDao().pending()).isEmpty()
        assertThat(result).isEqualTo(CatalogSave.SupplierDeleted)
    }

    /** Deleting a supplier deletes its products too: the supplier is the one to tell about. */
    @Test
    fun aProductDeletedWithItsSupplierIsRefusedForTheSupplier() = runTest {
        val deleted = aProduct(supplierId, id = productId, deletedAt = EDITED_AT)
        database.supplierDao().upsert(aSupplier(id = supplierId, deletedAt = EDITED_AT))
        database.productDao().upsert(deleted)

        assertThat(catalog.saveProduct(deleted.copy(updatedAt = savedAt, deletedAt = null), userId))
            .isEqualTo(CatalogSave.SupplierDeleted)
    }

    private suspend fun assertQueued(type: OutboxEntityType, entityId: UUID, payload: String) {
        val entry = database.outboxDao().pending().single()
        assertThat(Json.parseToJsonElement(entry.payload)).isEqualTo(Json.parseToJsonElement(payload))
        assertThat(entry).isEqualTo(
            OutboxEntryEntity(
                id = entry.id,
                entityType = type,
                entityId = entityId,
                payload = entry.payload,
                authorId = userId,
                createdAt = savedAt,
                status = OutboxStatus.PENDING,
                rejectionReason = null,
            ),
        )
    }

    /** A field of the payload of the only entry in the queue. */
    private suspend fun queuedField(name: String): String =
        Json.parseToJsonElement(database.outboxDao().pending().single().payload)
            .jsonObject.getValue(name).jsonPrimitive.content

    /** A time in the payload of each entry in the queue, in order. */
    private suspend fun queuedTimes(name: String): List<String> = database.outboxDao().pending().map {
        Json.parseToJsonElement(it.payload).jsonObject.getValue(name).jsonPrimitive.content
    }

    /** Makes the inserts into the real outbox table fail, as a full disk would: all of them, or those of [condition]. */
    private fun breakTheOutbox(condition: String = "") {
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER broken_outbox BEFORE INSERT ON outbox $condition " +
                "BEGIN SELECT RAISE(ABORT, 'broken outbox'); END",
        )
    }
}
