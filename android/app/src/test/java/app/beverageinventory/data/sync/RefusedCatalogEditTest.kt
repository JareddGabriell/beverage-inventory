package app.beverageinventory.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.beverageinventory.data.local.EDITED_AT
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.RestaurantSettingsEntity
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.toPayload
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.data.session.SessionFakes
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A catalog edit that the server refused, then the pull of the same cycle:
 * the phone goes back to the server's version (#60). The server's row did
 * not change, so only a pull from the start sends it again.
 */
@RunWith(AndroidJUnit4::class)
class RefusedCatalogEditTest {

    @get:Rule
    val phone = SyncPhone()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = UUID.randomUUID()

    /** What the server holds: every row on a pull from the start, nothing new after it. */
    private var serverRows: List<PulledChange> = emptyList()

    private fun serverHas(vararg rows: PulledChange) {
        serverRows = rows.toList()
        phone.pullAnswer = { since -> if (since == null) page(serverRows, cursor = "c1") else page(emptyList(), since) }
    }

    @Test
    fun aRejectedEditGivesWayToTheServersVersion() = runTest {
        phone.signIn(manager, role = "manager")
        val onServer = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        serverHas(onServer.pulled())
        sync()
        phone.catalog.saveSupplier(onServer.copy(name = "", updatedAt = EDITED_AT.plusSeconds(60)), manager)
        phone.resultOf = { it.answered("invalid", "NAME_REQUIRED") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(suppliers()).containsExactly(onServer)
        assertThat(phone.queue().map { it.status }).containsExactly(OutboxStatus.REJECTED)
    }

    /** It has no row on the server, so no pull can bring one back. The rejected entry still tells the user. */
    @Test
    fun aSupplierCreatedHereAndRejectedLeavesTheList() = runTest {
        phone.signIn(manager, role = "manager")
        val kept = aSupplier(name = "Distribuidora Aurora")
        serverHas(kept.pulled())
        sync()
        val created = aSupplier(name = "Bebidas Boreal", updatedAt = EDITED_AT.plusSeconds(60))
        phone.catalog.saveSupplier(created, manager)
        phone.resultOf = { it.answered("invalid", "UPDATED_AT_IN_FUTURE") }

        sync()

        assertThat(suppliers()).containsExactly(kept)
        assertThat(phone.queue().map { it.entityId to it.status }).containsExactly(created.id to OutboxStatus.REJECTED)
    }

    @Test
    fun aProductCreatedHereAndRejectedLeavesTheList() = runTest {
        phone.signIn(manager, role = "manager")
        val supplier = aSupplier()
        val kept = aProduct(supplier.id, name = "Suco de uva")
        serverHas(supplier.pulled(), kept.pulled())
        sync()
        val created = aProduct(supplier.id, name = "Agua tonica").copy(unitsPerPackage = 0)
        phone.catalog.saveProduct(created, manager)
        phone.resultOf = { it.answered("invalid", "UNITS_PER_PACKAGE_BELOW_ONE") }

        sync()

        assertThat(phone.database.productDao().observeBySupplier(supplier.id).first()).containsExactly(kept)
    }

    @Test
    fun aRejectedProductGivesWayToTheServersVersion() = runTest {
        phone.signIn(manager, role = "manager")
        val onServer = aProduct(UUID.randomUUID())
        serverHas(onServer.pulled())
        sync()
        phone.catalog.saveProduct(onServer.copy(unitsPerPackage = 0, updatedAt = EDITED_AT.plusSeconds(60)), manager)
        phone.resultOf = { it.answered("invalid", "UNITS_PER_PACKAGE_BELOW_ONE") }

        sync()

        assertThat(phone.database.productDao().observeBySupplier(onServer.supplierId).first()).containsExactly(onServer)
    }

    @Test
    fun aForbiddenEditGivesWayToTheServersVersion() = runTest {
        val staff = UUID.randomUUID()
        phone.signIn(staff)
        val onServer = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        serverHas(onServer.pulled())
        sync()
        phone.catalog.saveSupplier(onServer.copy(name = "Aurora", updatedAt = EDITED_AT.plusSeconds(60)), staff)
        phone.resultOf = { it.answered("forbidden", "STAFF_CANNOT_EDIT_CATALOG") }

        sync()

        assertThat(suppliers()).containsExactly(onServer)
    }

    /**
     * The row is not deleted while the server may have it (offline-sync.md):
     * the phone shows the refused version until the pull from the start
     * brings the server's, even across runs.
     */
    @Test
    fun aRejectedEditStaysShownUntilThePullFromTheStartReachesIt() = runTest {
        phone.signIn(manager, role = "manager")
        val other = aSupplier(name = "Bebidas Boreal")
        val onServer = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        serverHas(other.pulled(), onServer.pulled())
        sync()
        val refused = onServer.copy(name = "", updatedAt = EDITED_AT.plusSeconds(60))
        phone.catalog.saveSupplier(refused, manager)
        phone.resultOf = { it.answered("invalid", "NAME_REQUIRED") }
        var cutOff = true
        phone.pullAnswer = { since ->
            when (since) {
                null -> page(listOf(other.pulled()), cursor = "p1", hasMore = true)
                "p1" -> if (cutOff) dropped() else page(listOf(onServer.pulled()), cursor = "p2")
                else -> page(emptyList(), cursor = since)
            }
        }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())
        assertThat(suppliers()).containsExactlyInAnyOrder(other, refused)

        cutOff = false
        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())
        assertThat(suppliers()).containsExactlyInAnyOrder(other, onServer)
    }

    /**
     * Only a pull from the start that ends shows that the server has no row
     * for it, so it was never synced. Counts are append-only: a rejected
     * one stays.
     */
    @Test
    fun aRejectedCreationLeavesOnlyWhenThePullFromTheStartEnds() = runTest {
        phone.signIn(manager, role = "manager")
        val other = aSupplier(name = "Bebidas Boreal")
        serverHas(other.pulled())
        sync()
        val created = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT.plusSeconds(60))
        phone.catalog.saveSupplier(created, manager)
        val count = phone.count(manager)
        phone.resultOf = {
            if (it.type == "COUNT") it.answered("invalid", "UNKNOWN_PRODUCT") else it.answered("invalid", "UPDATED_AT_IN_FUTURE")
        }
        var cutOff = true
        phone.pullAnswer = { since ->
            when (since) {
                null -> page(emptyList(), cursor = "p1", hasMore = true)
                "p1" -> if (cutOff) dropped() else page(listOf(other.pulled()), cursor = "p2")
                else -> page(emptyList(), cursor = since)
            }
        }

        sync()
        assertThat(suppliers()).containsExactlyInAnyOrder(other, created)

        cutOff = false
        sync()
        assertThat(suppliers()).containsExactly(other)
        assertThat(phone.database.countDao().observeAll().first().map { it.count.id }).containsExactly(count)
        assertThat(phone.queue().map { it.status }).containsExactly(OutboxStatus.REJECTED, OutboxStatus.REJECTED)
    }

    /**
     * An edit older than the version the phone already pulled. The repository
     * no longer makes one (#63), so it is written as a build before that did,
     * with the clock behind.
     */
    @Test
    fun aStaleEditThatThePhoneStillShowsGivesWayToTheServersVersion() = runTest {
        phone.signIn(manager, role = "manager")
        val onServer = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        serverHas(onServer.pulled())
        sync()
        saveAsIs(onServer.copy(name = "Aurora", updatedAt = EDITED_AT.minusSeconds(60)))
        phone.resultOf = { it.answered("stale", "OLDER_THAN_STORED") }

        sync()

        assertThat(suppliers()).containsExactly(onServer)
        assertThat(phone.queue()).isEmpty()
    }

    @Test
    fun aRejectedEditFollowedByAPendingOneKeepsThePendingOne() = runTest {
        phone.signIn(manager, role = "manager")
        val onServer = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        serverHas(onServer.pulled())
        sync()
        val refused = onServer.copy(name = "", updatedAt = EDITED_AT.plusSeconds(60))
        val pending = onServer.copy(name = "Aurora Bebidas", updatedAt = EDITED_AT.plusSeconds(120))
        phone.catalog.saveSupplier(refused, manager)
        phone.catalog.saveSupplier(pending, manager)
        // The first edit is refused; the answer to the second does not match it, so it stays pending.
        phone.resultOf = { item ->
            if (item.payload.getValue("name").jsonPrimitive.content.isEmpty()) {
                item.answered("invalid", "NAME_REQUIRED")
            } else {
                PushResult(item.type, UUID.randomUUID().toString(), "applied")
            }
        }

        sync()

        assertThat(suppliers()).containsExactly(pending)
        assertThat(phone.queue().map { it.status }).containsExactly(OutboxStatus.REJECTED, OutboxStatus.PENDING)
        assertThat(phone.pulls.last()).isEqualTo("c1")
    }

    /** It already shows a newer version from the server, so there is nothing to pull again. */
    @Test
    fun aRefusedEditThatThePhoneNoLongerShowsDoesNotPullEverythingAgain() = runTest {
        phone.signIn(manager, role = "manager")
        val older = aSupplier(name = "Distribuidora Aurora", updatedAt = EDITED_AT)
        phone.catalog.saveSupplier(older, manager)
        val newer = older.copy(name = "Aurora Bebidas", updatedAt = EDITED_AT.plusSeconds(60))
        serverHas(newer.pulled())
        // The push loses its answer: the older edit is still pending when the newer version arrives.
        phone.losesAnswers = true
        sync()
        phone.losesAnswers = false
        phone.resultOf = { it.answered("stale", "OLDER_THAN_STORED") }

        sync()

        assertThat(suppliers()).containsExactly(newer)
        assertThat(phone.pulls.last()).isEqualTo("c1")
    }

    // The settings of the restaurant go back in the same way (#133).

    @Test
    fun aRefusedChangeOfTheSettingsGivesWayToTheServersVersion() = runTest {
        phone.signIn(manager, role = "manager")
        val onServer = RestaurantSettingsEntity("Olá!", EDITED_AT)
        serverHas(onServer.pulled())
        sync()
        phone.settings.save("", EDITED_AT.plusSeconds(60), manager)
        phone.resultOf = { it.answered("invalid", "TEXT_REQUIRED") }

        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())

        assertThat(phone.settings.observe().first()).isEqualTo(onServer)
        assertThat(phone.queue().map { it.status }).containsExactly(OutboxStatus.REJECTED)
    }

    /** The server has no settings yet, so the phone has none either, and the app shows its default. */
    @Test
    fun theFirstSettingsRefusedLeaveThePhoneWithNone() = runTest {
        phone.signIn(manager, role = "manager")
        serverHas()
        sync()
        phone.settings.save("", EDITED_AT, manager)
        phone.resultOf = { it.answered("invalid", "TEXT_REQUIRED") }

        sync()

        assertThat(phone.settings.observe().first()).isNull()
    }

    private fun dropped(): MockResponse = MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()

    /** Stores and queues the edit with the time it has, even when the stored version is newer. */
    private suspend fun saveAsIs(supplier: SupplierEntity) = OutboxWriter(phone.database, SessionFakes.clock).write(
        entityType = OutboxEntityType.SUPPLIER,
        entityId = supplier.id,
        payload = NetworkModule.json().encodeToString(supplier.toPayload()),
        authorId = manager,
    ) {
        phone.database.supplierDao().upsert(supplier)
    }

    private suspend fun suppliers(): List<SupplierEntity> = phone.database.supplierDao().observeAll().first()

    private suspend fun sync(): ListenableWorker.Result = TestListenableWorkerBuilder<SyncWorker>(context)
        .setWorkerFactory(SyncWorkerFactory({ phone.sender }, { phone.puller }))
        .build()
        .doWork()
}
