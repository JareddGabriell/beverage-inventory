package app.beverageinventory.shell

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.sync.SyncPhone
import app.beverageinventory.data.sync.SyncStateRepository
import app.beverageinventory.testing.MainDispatcherRule
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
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
    fun itFollowsTheQueueFromOfflineToSendingToSynced() = runTest {
        phone.signIn()
        phone.count()
        phone.count()
        val answer = CountDownLatch(1)
        phone.onPush = { answer.await(10, TimeUnit.SECONDS) }

        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Loading)
            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Offline(queued = 2))

            val run = launch { phone.sender.send() }

            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Sending(items = 2))
            answer.countDown()
            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Synced)
            run.join()
        }
    }

    /** Staff can do nothing about them, so the indicator does not read as offline (#59). */
    @Test
    fun whatWaitsForTheManagerReadsAsSyncedForStaff() = runTest {
        phone.catalog.saveSupplier(aSupplier(), UUID.randomUUID())
        phone.signIn()

        viewModel.uiState.test {
            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Loading)
            assertThat(awaitItem()).isEqualTo(SyncIndicatorUiState.Synced)
        }
    }
}
