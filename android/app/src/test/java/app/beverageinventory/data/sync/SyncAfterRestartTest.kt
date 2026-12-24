package app.beverageinventory.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.OutboxStatus
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The queue through the death of the process, on the app's database file. */
@RunWith(AndroidJUnit4::class)
class SyncAfterRestartTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @get:Rule
    val phone = SyncPhone { DatabaseModule.database(context) }

    @Test
    fun whatWasNotAcknowledgedBeforeTheProcessDiedIsSentAfterIt() = runTest {
        phone.signIn()
        val rejected = phone.count()
        phone.resultOf = { it.answered("invalid", "NO_ITEMS") }
        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())
        phone.resultOf = phone::appliedOnce
        val lost = phone.count()
        phone.losesAnswers = true
        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())
        val neverSent = phone.count()

        phone.restartProcess()
        phone.losesAnswers = false

        assertThat(phone.pendingIds()).containsExactly(lost, neverSent)
        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())
        assertThat(phone.pushedIds().last()).containsExactly(lost.toString(), neverSent.toString())
        assertThat(phone.queue().map { it.entityId to it.status }).containsExactly(rejected to OutboxStatus.REJECTED)
    }

    private suspend fun sync(): ListenableWorker.Result = TestListenableWorkerBuilder<SyncWorker>(context)
        .setWorkerFactory(SyncWorkerFactory { phone.sender })
        .build()
        .doWork()
}
