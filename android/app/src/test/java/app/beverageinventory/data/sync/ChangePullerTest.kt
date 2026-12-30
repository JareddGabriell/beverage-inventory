package app.beverageinventory.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.beverageinventory.data.local.CatalogSave
import app.beverageinventory.data.local.EDITED_AT
import app.beverageinventory.data.local.OrderWithItems
import app.beverageinventory.data.local.RestaurantSettingsEntity
import app.beverageinventory.data.local.SyncCursorEntity
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anEdit
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.anOrder
import app.beverageinventory.data.local.anOrderItem
import app.beverageinventory.data.local.observeLines
import app.beverageinventory.data.session.FakeAuthServer
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Pulling the server's changes into Room in the sync cycle of the worker (work-testing, in-memory Room). */
@RunWith(AndroidJUnit4::class)
class ChangePullerTest {

    @get:Rule
    val phone = SyncPhone()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = UUID.randomUUID()

    @Test
    fun thePullFollowsThePushAndPagesUntilThereIsNothingLeft() = runTest {
        phone.signIn()
        phone.count()
        val supplier = aSupplier()
        val product = aProduct(supplier.id)
        val bruno = UserEntity(id = UUID.randomUUID(), username = "bruno", active = true)
        val calls = CopyOnWriteArrayList<String>()
        phone.onPush = { calls += "push" }
        phone.onPull = { since -> calls += "pull since $since" }
        phone.pullAnswer = { since ->
            when (since) {
                null -> page(listOf(supplier.pulled(), bruno.pulled()), cursor = "c1", hasMore = true)
                else -> page(listOf(product.pulled()), cursor = "c2")
            }
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(calls).containsExactly("push", "pull since null", "pull since c1")
        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(phone.database.productDao().observeBySupplier(supplier.id).first()).containsExactly(product)
        assertThat(phone.database.userDao().observeAll().first()).containsExactly(bruno)
        assertThat(phone.cursor()).isEqualTo("c2")
    }

    @Test
    fun theNextCycleSendsBackTheLastCursorUnchanged() = runTest {
        phone.signIn()
        phone.pullAnswer = { since -> page(emptyList(), cursor = if (since == null) "c1" else "c2") }
        sync()

        sync()

        assertThat(phone.pulls).containsExactly(null, "c1")
    }

    @Test
    fun withNobodySignedInThereIsNoPull() = runTest {
        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.pulls).isEmpty()
    }

    @Test
    fun aPageThatCannotBeAppliedLeavesTheCursorOfThePageBefore() = runTest {
        phone.signIn()
        val first = aSupplier(name = "Distribuidora Aurora")
        val unreadable = PulledChange("SUPPLIER", buildJsonObject { put("id", UUID.randomUUID().toString()) })
        phone.pullAnswer = { since ->
            when (since) {
                null -> page(listOf(first.pulled()), cursor = "c1", hasMore = true)
                else -> page(listOf(aSupplier(name = "Bebidas Boreal").pulled(), unreadable), cursor = "c2")
            }
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(first)
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    @Test
    fun aChangeWithAnIdThatIsNotAUuidLeavesTheCursorAsItWas() = runTest {
        phone.signIn()
        val good = aSupplier().pulled()
        val badId = PulledChange("SUPPLIER", JsonObject(good.payload + ("id" to JsonPrimitive("not-a-uuid"))))
        phone.pullAnswer = { page(listOf(good, badId), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.database.supplierDao().observeAll().first()).isEmpty()
        assertThat(phone.cursor()).isNull()
    }

    @Test
    fun aDeletedSupplierAndItsDeletedProductsLeaveTheLists() = runTest {
        phone.signIn()
        val supplier = aSupplier()
        val product = aProduct(supplier.id)
        phone.pullAnswer = { page(listOf(supplier.pulled(), product.pulled()), cursor = "c1") }
        sync()
        val deletedAt = EDITED_AT.plusSeconds(60)
        phone.pullAnswer = {
            page(
                listOf(
                    supplier.copy(updatedAt = deletedAt, deletedAt = deletedAt).pulled(),
                    product.copy(updatedAt = deletedAt, deletedAt = deletedAt).pulled(),
                ),
                cursor = "c2",
            )
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.database.supplierDao().observeAll().first()).isEmpty()
        assertThat(phone.database.productDao().observeBySupplier(supplier.id).first()).isEmpty()
    }

    /** A server from before #123 still sends the minimum and the target stock. The columns stay unused. */
    @Test
    fun theStockLevelsOfAnOlderServerAreNotStored() = runTest {
        phone.signIn()
        val product = aProduct(UUID.randomUUID())
        val levels = mapOf("minStock" to JsonPrimitive(10), "targetStock" to JsonPrimitive(24))
        val pulled = PulledChange("PRODUCT", JsonObject(product.pulled().payload + levels))
        phone.pullAnswer = { page(listOf(pulled), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.database.productDao().find(product.id)).isEqualTo(product)
    }

    @Test
    fun aCountFromAnotherPhoneIsStoredWithItsItems() = runTest {
        phone.signIn()
        val count = aCount()
        val items = listOf(anItem(count.id), anItem(count.id))
        phone.pullAnswer = { page(listOf(count.pulled(items)), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        val stored = phone.database.countDao().observeAll().first()
        assertThat(stored.map { it.count }).containsExactly(count)
        assertThat(stored.flatMap { it.items }).containsExactlyInAnyOrder(*items.toTypedArray())
    }

    /** Counts are append-only (offline-sync.md): the copy from the server is the same count. */
    @Test
    fun aCountThisPhoneSentComesBackInThePullWithoutAnError() = runTest {
        phone.signIn()
        phone.count()
        val sent = phone.database.countDao().observeAll().first().single()
        phone.pullAnswer = { page(listOf(sent.count.pulled(sent.items)), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.database.countDao().observeAll().first().map { it.count }).containsExactly(sent.count)
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    // The reports (#133).

    @Test
    fun aCountKeepsItsStart() = runTest {
        phone.signIn()
        val count = aCount().copy(startedAt = EDITED_AT.minusSeconds(900))
        phone.pullAnswer = { page(listOf(count.pulled(listOf(anItem(count.id)))), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.database.countDao().observeAll().first().map { it.count }).containsExactly(count)
    }

    /** A page may end between a count and its edits, or start with them after a pull from the start. */
    @Test
    fun editsAndOrdersAreStoredAlsoBeforeTheirCount() = runTest {
        phone.signIn()
        val count = aCount()
        val item = anItem(count.id, quantity = 7)
        val older = anEdit(count.id, item.productId, newQuantity = 9, editedAt = EDITED_AT.plusSeconds(1))
        val newer = anEdit(count.id, item.productId, newQuantity = 12, editedAt = EDITED_AT.plusSeconds(2))
        val added = anEdit(count.id, UUID.randomUUID(), newQuantity = 3, oldQuantity = null)
        val order = anOrder(count.id)
        val items = listOf(anOrderItem(order.id), anOrderItem(order.id, packages = 5))
        phone.pullAnswer = { since ->
            if (since == null) {
                page(listOf(newer.pulled(), order.pulled(items), added.pulled()), cursor = "p1", hasMore = true)
            } else {
                page(listOf(count.pulled(listOf(item)), older.pulled()), cursor = "p2")
            }
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        val lines = phone.database.countDao().observeLines(count.id).first()
        assertThat(lines.map { it.productId to it.quantity })
            .containsExactlyInAnyOrder(item.productId to 12, added.productId to 3)
        val stored = phone.database.supplierOrderDao().observeOfCount(count.id).first().single()
        assertThat(stored.order).isEqualTo(order)
        assertThat(stored.items).containsExactlyInAnyOrder(*items.toTypedArray())
    }

    /** Append-only, as the counts: the copy from the server is the same edit and the same order. */
    @Test
    fun anEditAndAnOrderThisPhoneSentComeBackInThePullWithoutAnError() = runTest {
        phone.signIn(manager, role = "manager")
        val count = phone.count(manager)
        val edit = anEdit(count, UUID.randomUUID(), authorId = manager)
        val order = anOrder(count, authorId = manager)
        val items = listOf(anOrderItem(order.id))
        phone.counts.saveEdit(edit)
        phone.orders.saveOrder(order, items)
        phone.pullAnswer = { page(listOf(edit.pulled(), order.pulled(items)), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.cursor()).isEqualTo("c1")
        assertThat(phone.database.supplierOrderDao().observeOfCount(count).first()).containsExactly(OrderWithItems(order, items))
    }

    @Test
    fun theSettingsOfTheServerAreStoredAndANewerVersionReplacesThem() = runTest {
        phone.signIn()
        val first = RestaurantSettingsEntity("Olá!", EDITED_AT)
        val second = RestaurantSettingsEntity("Bom dia! 50% gelado", EDITED_AT.plusSeconds(60))
        phone.pullAnswer = { since -> page(listOf((if (since == null) first else second).pulled()), cursor = "c${since.orEmpty()}") }

        sync()
        assertThat(phone.settings.observe().first()).isEqualTo(first)

        sync()
        assertThat(phone.settings.observe().first()).isEqualTo(second)
    }

    @Test
    fun aPendingChangeOfTheSettingsIsKeptAgainstAnOlderServerVersion() = runTest {
        phone.signIn(manager, role = "manager")
        phone.settings.save("O meu", EDITED_AT.plusSeconds(60), manager)
        phone.losesAnswers = true
        phone.pullAnswer = { page(listOf(RestaurantSettingsEntity("O do servidor", EDITED_AT).pulled()), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.settings.observe().first()?.orderHeader).isEqualTo("O meu")
        assertThat(phone.pendingIds()).containsExactly(RestaurantSettingsEntity.ID)
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    /** Last-write-wins: the server will answer stale to the pending change. */
    @Test
    fun newerSettingsOfTheServerReplaceAnOlderPendingChange() = runTest {
        phone.signIn(manager, role = "manager")
        phone.settings.save("O meu", EDITED_AT, manager)
        phone.losesAnswers = true
        val newer = RestaurantSettingsEntity("O do servidor", EDITED_AT.plusSeconds(60))
        phone.pullAnswer = { page(listOf(newer.pulled()), cursor = "c1") }

        sync()

        assertThat(phone.settings.observe().first()).isEqualTo(newer)
    }

    @Test
    fun aPendingLocalEditIsKeptAgainstAnOlderServerVersion() = runTest {
        phone.signIn(manager, role = "manager")
        val supplier = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        val edited = supplier.copy(name = "Distribuidora Aurora Ltda", updatedAt = EDITED_AT.plusSeconds(60))
        phone.catalog.saveSupplier(edited, manager)
        // The push never gets its answer, so the edit is still pending when the pull comes.
        phone.losesAnswers = true
        phone.pullAnswer = { page(listOf(supplier.pulled()), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(edited)
        assertThat(phone.pendingIds()).containsExactly(edited.id)
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    @Test
    fun aPendingProductEditIsKeptAgainstAnOlderServerVersion() = runTest {
        phone.signIn(manager, role = "manager")
        val product = aProduct(UUID.randomUUID())
        val edited = product.copy(unitsPerPackage = 12, updatedAt = EDITED_AT.plusSeconds(60))
        phone.catalog.saveProduct(edited, manager)
        phone.losesAnswers = true
        phone.pullAnswer = { page(listOf(product.pulled()), cursor = "c1") }

        sync()

        assertThat(phone.database.productDao().observeBySupplier(product.supplierId).first()).containsExactly(edited)
    }

    /**
     * The immediate and the periodic work can overlap: a page asked for
     * before this phone's edit reached the server may be applied after the
     * server took it. The edit is no longer pending, and still stays.
     */
    @Test
    fun anEditTheServerTookStaysAgainstAnOlderVersionOnALatePage() = runTest {
        phone.signIn(manager, role = "manager")
        val older = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        val edited = older.copy(name = "Distribuidora Aurora Ltda", updatedAt = EDITED_AT.plusSeconds(60))
        phone.catalog.saveSupplier(edited, manager)
        phone.pullAnswer = { page(listOf(older.pulled()), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.queue()).isEmpty()
        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(edited)
    }

    /** Last-write-wins: the server will answer stale to the pending edit. */
    @Test
    fun aNewerServerVersionReplacesAnOlderPendingEdit() = runTest {
        phone.signIn(manager, role = "manager")
        val edited = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        phone.catalog.saveSupplier(edited, manager)
        phone.losesAnswers = true
        val newer = edited.copy(name = "Distribuidora Aurora Ltda", updatedAt = EDITED_AT.plusSeconds(60))
        phone.pullAnswer = { page(listOf(newer.pulled()), cursor = "c1") }

        sync()

        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(newer)
    }

    /** The delete has not reached the server yet, so its page still has the product (#64). */
    @Test
    fun aProductDeletedHereDoesNotComeBackWithAnOlderPage() = runTest {
        phone.signIn(manager, role = "manager")
        val supplier = aSupplier(updatedAt = EDITED_AT)
        val product = aProduct(supplier.id)
        phone.database.supplierDao().upsert(supplier)
        phone.database.productDao().upsert(product)
        phone.catalog.deleteProduct(product.id, EDITED_AT.plusSeconds(60), manager)
        phone.losesAnswers = true
        phone.pullAnswer = { page(listOf(product.pulled()), cursor = "c1") }

        sync()

        assertThat(phone.database.productDao().observeBySupplier(supplier.id).first()).isEmpty()
        assertThat(phone.pendingIds()).containsExactly(product.id)
    }

    /** The editor was open since before the pull, so it still has the supplier and the product as they were (#64). */
    @Test
    fun anEditSavedAfterThePullOfADeleteIsRefused() = runTest {
        phone.signIn(manager, role = "manager")
        val supplier = aSupplier(updatedAt = EDITED_AT)
        val product = aProduct(supplier.id)
        phone.database.supplierDao().upsert(supplier)
        phone.database.productDao().upsert(product)
        val deletedAt = EDITED_AT.plusSeconds(60)
        phone.pullAnswer = {
            page(
                listOf(
                    product.copy(updatedAt = deletedAt, deletedAt = deletedAt).pulled(),
                    supplier.copy(updatedAt = deletedAt, deletedAt = deletedAt).pulled(),
                ),
                cursor = "c1",
            )
        }
        sync()

        val later = deletedAt.plusSeconds(60)
        val results = listOf(
            phone.catalog.saveSupplier(supplier.copy(updatedAt = later), manager),
            phone.catalog.saveProduct(product.copy(updatedAt = later), manager),
        )

        assertThat(results).containsExactly(CatalogSave.SupplierDeleted, CatalogSave.SupplierDeleted)
        assertThat(phone.database.supplierDao().observeAll().first()).isEmpty()
        assertThat(phone.database.productDao().observeBySupplier(supplier.id).first()).isEmpty()
        assertThat(phone.queue()).isEmpty()
    }

    /**
     * Another run (the periodic work runs apart from the immediate one) asks
     * for a pull from the start while this one waits for a page: the page is
     * not saved over it.
     */
    @Test
    fun aCursorClearedDuringAPullIsNotWrittenOverByThatPull() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("c1"))
        val supplier = aSupplier()
        phone.onPull = { since -> if (since == "c1") runBlocking { phone.database.syncCursorDao().clear() } }
        phone.pullAnswer = { since ->
            if (since == null) page(listOf(supplier.pulled()), cursor = "c3") else page(emptyList(), cursor = "c2")
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.pulls).containsExactly("c1", null)
        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(phone.cursor()).isEqualTo("c3")
    }

    /** v2 has these four types; a type added later is left out, and the rest of the page applies. */
    @Test
    fun aChangeOfATypeThisBuildDoesNotKnowIsLeftOut() = runTest {
        phone.signIn()
        val supplier = aSupplier()
        val unknown = PulledChange("PRICE_LIST", buildJsonObject { put("id", UUID.randomUUID().toString()) })
        phone.pullAnswer = { page(listOf(unknown, supplier.pulled()), cursor = "c1") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    /** Another run saved a page while this one waited for its own: this page is dropped, and the pull goes on from there. */
    @Test
    fun aCursorMovedByAnotherRunDuringAPullIsWhereThePullGoesOn() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("c1"))
        val supplier = aSupplier()
        phone.onPull = { since -> if (since == "c1") runBlocking { phone.database.syncCursorDao().save(SyncCursorEntity("c5")) } }
        phone.pullAnswer = { since ->
            if (since == "c5") page(listOf(supplier.pulled()), cursor = "c6") else page(emptyList(), cursor = "c2")
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.pulls).containsExactly("c1", "c5")
        assertThat(phone.cursor()).isEqualTo("c6")
    }

    /** A page that says there is more, with the cursor it was asked with, would be asked for again and again. */
    @Test
    fun aServerThatGivesBackTheSameCursorWithMoreToComeIsNotAskedAgainAndAgain() = runTest {
        phone.signIn()
        phone.pullAnswer = { since ->
            // A safety net for this test: stop the loop after a few pulls.
            if (phone.pulls.size > 3) FakeAuthServer.status(500) else page(emptyList(), cursor = "c1", hasMore = true)
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.pulls).containsExactly(null, "c1")
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    /** The server refuses a cursor it did not issue (decided in #58): the phone pulls again from the start. */
    @Test
    fun aRefusedCursorIsDroppedAndThePullStartsAgainFromTheBeginning() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("from-another-server"))
        val supplier = aSupplier()
        phone.pullAnswer = { since ->
            if (since == null) page(listOf(supplier.pulled()), cursor = "c1") else cursorRefused()
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.pulls).containsExactly("from-another-server", null)
        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    @Test
    fun aRefusedCursorThatAnotherRunReplacedMeanwhileIsNotDropped() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("from-another-server"))
        phone.onPull = { since ->
            if (since == "from-another-server") runBlocking { phone.database.syncCursorDao().save(SyncCursorEntity("c5")) }
        }
        phone.pullAnswer = { since -> if (since == "c5") page(emptyList(), cursor = "c6") else cursorRefused() }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.pulls).containsExactly("from-another-server", "c5")
    }

    /** A 400 that names a field (the version of a build the server no longer takes) is not about the cursor. */
    @Test
    fun aRefusalOfTheRequestKeepsTheCursor() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("c1"))
        phone.pullAnswer = { versionRefused() }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.pulls).containsExactly("c1")
        assertThat(phone.cursor()).isEqualTo("c1")
    }

    /** Then the refusal is not about the cursor: the run tries again later. */
    @Test
    fun aPullRefusedWithoutACursorTriesAgainLater() = runTest {
        phone.signIn()
        phone.pullAnswer = { cursorRefused() }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        assertThat(phone.pulls).containsExactly(null)
    }

    /** The problem the server answers for a cursor it did not issue: no invalid field. */
    private fun cursorRefused() = problem(
        """{"type":"about:blank","title":"Bad Request","status":400,""" +
            """"detail":"The cursor is not one this server issued. Pull again without a cursor."}""",
    )

    /** The problem of Bean Validation: it lists the invalid fields. */
    private fun versionRefused() = problem(
        """{"type":"about:blank","title":"Bad Request","status":400,""" +
            """"errors":[{"field":"pull.version","message":"must match \"v2\""}]}""",
    )

    private fun problem(body: String) = MockResponse.Builder()
        .code(400)
        .addHeader("Content-Type", "application/problem+json")
        .body(body)
        .build()

    private suspend fun sync(): ListenableWorker.Result = TestListenableWorkerBuilder<SyncWorker>(context)
        .setWorkerFactory(SyncWorkerFactory({ phone.sender }, { phone.puller }))
        .build()
        .doWork()
}
