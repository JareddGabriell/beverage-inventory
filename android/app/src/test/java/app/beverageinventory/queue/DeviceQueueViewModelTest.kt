package app.beverageinventory.queue

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anOrder
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.sync.DeviceQueueRepository
import app.beverageinventory.data.sync.PulledChange
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.page
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Clock
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The queue screen's state, on the real outbox, user directory and puller (#62). */
@RunWith(AndroidJUnit4::class)
class DeviceQueueViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    /** 12:00 UTC is 09:00 in São Paulo, so the time shows on the phone's own clock. */
    private val clock = Clock.fixed(SessionFakes.NOW, ZoneId.of("America/Sao_Paulo"))
    private val madeAt = "14/03/2026 09:00"

    private val me = UUID.randomUUID()
    private val bruno = UUID.randomUUID()

    private val viewModel by lazy {
        DeviceQueueViewModel(DeviceQueueRepository(phone.database, phone.sessions, NetworkModule.json()), clock)
    }

    @Test
    fun itIsLoadingUntilTheQueueIsRead() = runTest {
        phone.signIn(me)

        assertThat(viewModel.uiState.value.pending).isNull()
    }

    @Test
    fun eachPendingChangeSaysWhatItIsWhoMadeItAndWhen() = runTest {
        phone.signIn(me, role = "manager")
        phone.database.userDao().upsert(UserEntity(bruno, "bruno", active = true))
        val aurora = aSupplier(name = "Distribuidora Aurora")
        val boreal = aSupplier(name = "Bebidas Boreal")
        phone.catalog.saveSupplier(aurora, me)
        phone.catalog.saveProduct(aProduct(aurora.id, name = "Suco de uva"), bruno)
        phone.count(author = bruno)
        phone.catalog.saveSupplier(boreal, me)
        phone.catalog.deleteSupplier(boreal.id, SessionFakes.NOW, me)

        viewModel.uiState.test {
            assertThat(awaitLoaded().pending).isEqualTo(
                listOf(
                    QueueItem(1, QueueItemKind.Supplier, "Distribuidora Aurora", SessionFakes.USERNAME, madeAt),
                    QueueItem(2, QueueItemKind.Product, "Suco de uva", "bruno", madeAt),
                    QueueItem(3, QueueItemKind.Count, name = null, "bruno", madeAt),
                    QueueItem(4, QueueItemKind.Supplier, "Bebidas Boreal", SessionFakes.USERNAME, madeAt),
                    QueueItem(5, QueueItemKind.SupplierDeletion, "Bebidas Boreal", SessionFakes.USERNAME, madeAt),
                ),
            )
        }
    }

    /** An edit has the name of its product and an order the one of its supplier, deleted or not (#133). */
    @Test
    fun editsOrdersAndSettingsSayWhatTheyAre() = runTest {
        phone.signIn(me, role = "manager")
        val aurora = aSupplier(name = "Distribuidora Aurora", deletedAt = SessionFakes.NOW)
        val juice = aProduct(aurora.id, name = "Suco de uva", deletedAt = SessionFakes.NOW)
        phone.database.supplierDao().upsert(aurora)
        phone.database.productDao().upsert(juice)
        val count = UUID.randomUUID()
        phone.edit(count, author = me, productId = juice.id)
        phone.edit(count, author = me)
        phone.orders.saveOrder(anOrder(count, aurora.id, authorId = me), emptyList())
        phone.settings.save("Olá!", SessionFakes.NOW, me)

        viewModel.uiState.test {
            assertThat(awaitLoaded().pending).isEqualTo(
                listOf(
                    QueueItem(1, QueueItemKind.CountEdit, "Suco de uva", SessionFakes.USERNAME, madeAt),
                    QueueItem(2, QueueItemKind.CountEdit, name = null, SessionFakes.USERNAME, madeAt),
                    QueueItem(3, QueueItemKind.Order, "Distribuidora Aurora", SessionFakes.USERNAME, madeAt),
                    QueueItem(4, QueueItemKind.Settings, name = null, SessionFakes.USERNAME, madeAt),
                ),
            )
        }
    }

    /** A count of an author that this phone has not pulled yet. */
    @Test
    fun anAuthorThisPhoneDoesNotKnowHasNoName() = runTest {
        phone.signIn(me)
        phone.count(author = UUID.randomUUID())

        viewModel.uiState.test {
            assertThat(awaitLoaded().pending).isEqualTo(
                listOf(QueueItem(1, QueueItemKind.Count, name = null, author = null, time = madeAt)),
            )
        }
    }

    /** An entry this build cannot read, from an older build or a damaged row: the screen still shows the rest. */
    @Test
    fun anEntryThatCannotBeReadHasNoName() = runTest {
        phone.signIn(me)
        phone.database.outboxDao().insert(
            OutboxEntryEntity(
                entityType = OutboxEntityType.SUPPLIER,
                entityId = UUID.randomUUID(),
                payload = "{}",
                authorId = me,
                createdAt = SessionFakes.NOW,
            ),
        )
        phone.count(author = me)

        viewModel.uiState.test {
            assertThat(awaitLoaded().pending).isEqualTo(
                listOf(
                    QueueItem(1, QueueItemKind.Supplier, name = null, author = SessionFakes.USERNAME, time = madeAt),
                    QueueItem(2, QueueItemKind.Count, name = null, author = SessionFakes.USERNAME, time = madeAt),
                ),
            )
        }
    }

    /** Queued before the package types and the counts of the whole stock (#118), and with the stock levels (#123). */
    @Test
    fun theEntriesOfAnOlderBuildStillSayWhatTheyAre() = runTest {
        phone.signIn(me)
        val older = listOf(
            OutboxEntityType.PRODUCT to """{"id":"$bruno","supplierId":"$bruno","name":"Suco de uva","description":null,""" +
                """"unitsPerPackage":6,"minStock":10,"targetStock":24,"updatedAt":"2026-03-14T12:00:00Z","deletedAt":null}""",
            OutboxEntityType.COUNT to """{"id":"$bruno","supplierId":"$bruno","authorId":"$me",""" +
                """"countedAt":"2026-03-14T12:00:00Z","items":[]}""",
        )
        for ((type, payload) in older) {
            phone.database.outboxDao().insert(OutboxEntryEntity(entityType = type, entityId = bruno, payload = payload, authorId = me, createdAt = SessionFakes.NOW))
        }

        viewModel.uiState.test {
            assertThat(awaitLoaded().pending).isEqualTo(
                listOf(
                    QueueItem(1, QueueItemKind.Product, "Suco de uva", SessionFakes.USERNAME, madeAt),
                    QueueItem(2, QueueItemKind.Count, name = null, author = SessionFakes.USERNAME, time = madeAt),
                ),
            )
        }
    }

    @Test
    fun whatTheServerRejectedComesApartWithItsReason() = runTest {
        phone.signIn(me)
        phone.count(author = me)
        phone.count(author = me)
        phone.database.outboxDao().reject(1, "NO_ITEMS")

        viewModel.uiState.test {
            val state = awaitLoaded()
            assertThat(state.rejected).containsExactly(
                QueueItem(1, QueueItemKind.Count, null, SessionFakes.USERNAME, madeAt, rejectionReason = "NO_ITEMS"),
            )
            assertThat(state.pending).isEqualTo(listOf(QueueItem(2, QueueItemKind.Count, null, SessionFakes.USERNAME, madeAt)))
        }
    }

    @Test
    fun aStuckPullSaysSinceWhenUntilAPullFinishes() = runTest {
        phone.signIn(me)
        val unreadable = PulledChange("SUPPLIER", buildJsonObject { put("id", UUID.randomUUID().toString()) })
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()

        viewModel.uiState.test {
            val stuck = awaitLoaded()
            assertThat(stuck.notReceivingSince).isEqualTo(madeAt)
            assertThat(stuck.pending).isEqualTo(emptyList())

            phone.pullAnswer = { page(emptyList(), cursor = "c1") }
            phone.puller.pull()

            assertThat(awaitItem().notReceivingSince).isNull()
        }
    }

    /** The first state after the loading one, which a StateFlow may skip (see SyncIndicatorViewModelTest). */
    private suspend fun ReceiveTurbine<DeviceQueueUiState>.awaitLoaded(): DeviceQueueUiState {
        val first = awaitItem()
        return if (first.pending == null) awaitItem() else first
    }
}
