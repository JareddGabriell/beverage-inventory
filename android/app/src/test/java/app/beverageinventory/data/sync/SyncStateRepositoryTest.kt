package app.beverageinventory.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The state behind the sync indicator. */
@RunWith(AndroidJUnit4::class)
class SyncStateRepositoryTest {

    @get:Rule
    val phone = SyncPhone()

    private val states by lazy { SyncStateRepository(phone.database, phone.sessions, phone.sender).state }

    @Test
    fun itGoesFromQueuedToSendingToSynced() = runTest {
        phone.signIn()
        phone.count()
        val answer = CountDownLatch(1)
        phone.onPush = { answer.await(10, TimeUnit.SECONDS) }

        states.test {
            assertThat(awaitItem()).isEqualTo(SyncState.Offline(queued = 1))
            phone.count()
            assertThat(awaitItem()).isEqualTo(SyncState.Offline(queued = 2))

            val run = launch { phone.sender.send() }

            assertThat(awaitItem()).isEqualTo(SyncState.Sending(items = 2))
            answer.countDown()
            assertThat(awaitItem()).isEqualTo(SyncState.Synced())
            run.join()
            expectNoEvents()
        }
    }

    @Test
    fun itGoesBackToQueuedWhenTheServerDoesNotAnswer() = runTest {
        phone.signIn()
        phone.count()
        phone.losesAnswers = true

        states.test {
            assertThat(awaitItem()).isEqualTo(SyncState.Offline(queued = 1))

            phone.sender.send()

            assertThat(awaitItem()).isEqualTo(SyncState.Sending(items = 1))
            assertThat(awaitItem()).isEqualTo(SyncState.Offline(queued = 1))
        }
    }

    /** They are shown on the queue screen; nothing sends them any more. */
    @Test
    fun rejectedItemsAreNotQueued() = runTest {
        phone.signIn()
        phone.count()
        phone.resultOf = { it.answered("invalid", "NO_ITEMS") }
        phone.sender.send()

        states.test { assertThat(awaitItem()).isEqualTo(SyncState.Synced()) }
    }

    /** Staff can do nothing about them, so they do not read as offline. */
    @Test
    fun theManagersCatalogEditsAreCountedApartWhileStaffIsSignedIn() = runTest {
        val manager = UUID.randomUUID()
        phone.catalog.saveSupplier(aSupplier(), manager)
        phone.signIn()

        states.test {
            assertThat(awaitItem()).isEqualTo(SyncState.Synced(waitingForManager = 1))

            phone.signIn(manager, role = "manager")

            assertThat(awaitItem()).isEqualTo(SyncState.Offline(queued = 1))
        }
    }

    /** The phone is online and staff can do nothing about it. */
    @Test
    fun aCountThatWaitsForAProductOfTheManagerWaitsForTheManager() = runTest {
        val product = aProduct(supplierId = UUID.randomUUID())
        phone.catalog.saveProduct(product, UUID.randomUUID())
        phone.count(productId = product.id)
        phone.signIn()
        phone.resultOf = { it.answered("invalid", "UNKNOWN_PRODUCT") }

        states.test {
            // The product waits already, and nothing tells yet that the count will.
            assertThat(awaitItem()).isEqualTo(SyncState.Offline(queued = 2))

            phone.sender.send()

            assertThat(awaitItem()).isEqualTo(SyncState.Sending(items = 1))
            assertThat(awaitItem()).isEqualTo(SyncState.Synced(waitingForManager = 2))
        }
    }

    /** The queue is all sent, but the changes of the other phones do not arrive (#62). */
    @Test
    fun aStuckPullWithAnEmptyQueueIsNotSyncedUntilAPullFinishes() = runTest {
        phone.signIn()
        val unreadable = PulledChange("SUPPLIER", buildJsonObject { put("id", UUID.randomUUID().toString()) })
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()

        states.test {
            assertThat(awaitItem()).isEqualTo(SyncState.NotReceiving)

            phone.pullAnswer = { page(emptyList(), cursor = "c1") }
            phone.puller.pull()

            assertThat(awaitItem()).isEqualTo(SyncState.Synced())
        }
    }

    /** Not receiving says more than "2 na fila": what waits for the manager shows on the queue screen. */
    @Test
    fun aStuckPullHidesWhatWaitsForTheManager() = runTest {
        phone.catalog.saveSupplier(aSupplier(), UUID.randomUUID())
        phone.signIn()
        val unreadable = PulledChange("SUPPLIER", buildJsonObject { put("id", UUID.randomUUID().toString()) })
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()

        states.test { assertThat(awaitItem()).isEqualTo(SyncState.NotReceiving) }
    }
}
