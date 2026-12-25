package app.beverageinventory.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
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

    @Test
    fun aPullCutOffBetweenTwoPagesGoesOnAfterTheProcessDiedFromThePageItHad() = runTest {
        phone.signIn()
        val supplier = aSupplier()
        val product = aProduct(supplier.id)
        phone.pullAnswer = { since ->
            when (since) {
                null -> page(listOf(supplier.pulled()), cursor = "c1", hasMore = true)
                else -> MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
            }
        }
        assertThat(sync()).isEqualTo(ListenableWorker.Result.retry())

        phone.restartProcess()
        phone.pullAnswer = { page(listOf(product.pulled()), cursor = "c2") }
        // OkHttp retries a GET whose connection dropped: count only the pulls after the restart.
        val beforeRestart = phone.pulls.size

        assertThat(phone.cursor()).isEqualTo("c1")
        assertThat(sync()).isEqualTo(ListenableWorker.Result.success())
        assertThat(phone.pulls.drop(beforeRestart)).containsExactly("c1")
        assertThat(phone.database.supplierDao().observeAll().first()).containsExactly(supplier)
        assertThat(phone.database.productDao().observeBySupplier(supplier.id).first()).containsExactly(product)
        assertThat(phone.cursor()).isEqualTo("c2")
    }

    private suspend fun sync(): ListenableWorker.Result = TestListenableWorkerBuilder<SyncWorker>(context)
        .setWorkerFactory(SyncWorkerFactory({ phone.sender }, { phone.puller }))
        .build()
        .doWork()
}
