package app.beverageinventory.shell

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.sync.PulledChange
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.SyncStateRepository
import app.beverageinventory.data.sync.answered
import app.beverageinventory.data.sync.page
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.ReceiveTurbine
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

/** What the sync indicator shows for each state of the sync, on the real queue and sender. */
@RunWith(AndroidJUnit4::class)
class SyncIndicatorViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val phone = SyncPhone()

    private val viewModel by lazy {
        SyncIndicatorViewModel(SyncStateRepository(phone.database, phone.sessions, phone.sender))
    }

    @Test
    fun itIsLoadingUntilTheQueueIsRead() = runTest {
        phone.signIn()

        assertThat(viewModel.uiState.value).isEqualTo(SyncIndicatorUiState.Loading)
    }

    @Test
    fun itFollowsTheQueueFromOfflineToSendingToSynced() = runTest {
        phone.signIn()
        phone.count()
        phone.count()
        val answer = CountDownLatch(1)
        phone.onPush = { answer.await(10, TimeUnit.SECONDS) }

        viewModel.uiState.test {
            assertThat(awaitLoaded()).isEqualTo(SyncIndicatorUiState.Offline(queued = 2))

            val run = launch { phone.sender.send() }

            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Sending(items = 2))
            answer.countDown()
            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Synced)
            run.join()
        }
    }

    /** It is not on the server yet, so it is pending. The phone may be online, so it is not offline (#59). */
    @Test
    fun whatWaitsForTheManagerIsPendingForStaff() = runTest {
        phone.catalog.saveSupplier(aSupplier(), UUID.randomUUID())
        phone.signIn()

        viewModel.uiState.test {
            assertThat(awaitLoaded()).isEqualTo(SyncIndicatorUiState.WaitingForManager(items = 1))
        }
    }

    /** The queue screen is where they show (#62). */
    @Test
    fun whatTheServerRejectedIsNotPending() = runTest {
        phone.signIn()
        phone.count()
        phone.resultOf = { it.answered("invalid", "NO_ITEMS") }
        phone.sender.send()

        viewModel.uiState.test {
            assertThat(awaitLoaded()).isEqualTo(SyncIndicatorUiState.Synced)
        }
    }

    /** Not "Sincronizado": the changes of the other phones do not arrive (#62). */
    @Test
    fun aStuckPullIsNotSynced() = runTest {
        phone.signIn()
        val unreadable = PulledChange("SUPPLIER", buildJsonObject { put("id", UUID.randomUUID().toString()) })
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()

        viewModel.uiState.test {
            assertThat(awaitLoaded()).isEqualTo(SyncIndicatorUiState.NotReceiving)
        }
    }

    /**
     * The first state after Loading. A StateFlow keeps only its latest value:
     * Room answers on its own thread as soon as the collection starts, and may
     * replace Loading before Turbine reads it, so Loading may or may not come.
     */
    private suspend fun ReceiveTurbine<SyncIndicatorUiState>.awaitLoaded(): SyncIndicatorUiState {
        val first = awaitItem()
        return if (first == SyncIndicatorUiState.Loading) awaitItem() else first
    }
}
