package app.beverageinventory.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.beverageinventory.data.session.SessionFakes
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The outbox sent by WorkManager (work-testing): the work is enqueued by the
 * production scheduler, and the test driver decides when there is a network.
 */
@RunWith(AndroidJUnit4::class)
class SyncWorkerTest {

    @get:Rule
    val phone = SyncPhone()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val factory = SyncWorkerFactory({ phone.sender }, { phone.puller })
    private val scheduler = SyncScheduler { WorkManager.getInstance(context) }

    /** The clock of WorkManager: a retry waits for it. */
    @Volatile
    private var now = SessionFakes.NOW

    @Before
    fun startWorkManager() = WorkManagerTestInitHelper.initializeTestWorkManager(
        context,
        Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setWorkerCoroutineContext(Dispatchers.Unconfined)
            .setWorkerFactory(factory)
            .setClock { now.toEpochMilli() }
            .build(),
    )

    @After
    fun closeWorkManager() = WorkManagerTestInitHelper.closeWorkDatabase()

    @Test
    fun theQueueWaitsForANetworkAndThenGoes() = runTest {
        phone.signIn()
        val count = phone.count()

        scheduler.syncNow()

        val waiting = work(SyncScheduler.NOW) { true }
        assertThat(waiting.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(waiting.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(phone.pushes).isEmpty()
        assertThat(phone.pendingIds()).containsExactly(count)

        connect(waiting)

        work(SyncScheduler.NOW) { it.state == WorkInfo.State.SUCCEEDED }
        assertThat(phone.queue()).isEmpty()
    }

    /**
     * The server takes a used refresh token again for 60 seconds only
     * (security.md), so the first retry has to come well before that.
     */
    @Test
    fun theFirstRetryComesAfter10SecondsAndEachNextOneAfterTwiceAsLong() = runTest {
        phone.signIn()
        phone.count()
        phone.losesAnswers = true
        scheduler.syncNow()
        connect(work(SyncScheduler.NOW) { true })

        val first = work(SyncScheduler.NOW) { it.isWaitingForRetry(1) }
        assertThat(waitOf(first)).isEqualTo(Duration.ofSeconds(10))

        now += Duration.ofSeconds(10)
        connect(first)
        val second = work(SyncScheduler.NOW) { it.isWaitingForRetry(2) }
        assertThat(waitOf(second)).isEqualTo(Duration.ofSeconds(20))

        phone.losesAnswers = false
        now += Duration.ofSeconds(20)
        connect(second)
        work(SyncScheduler.NOW) { it.state == WorkInfo.State.SUCCEEDED }
        assertThat(phone.queue()).isEmpty()
    }

    /** Otherwise a count saved while the server is back would wait for the retry of an older one. */
    @Test
    fun aNewChangeDoesNotWaitForTheRetryOfAnOlderOne() = runTest {
        phone.signIn()
        phone.count()
        phone.losesAnswers = true
        scheduler.syncNow()
        connect(work(SyncScheduler.NOW) { true })
        val retry = work(SyncScheduler.NOW) { it.isWaitingForRetry(1) }

        scheduler.syncNow()

        val fresh = work(SyncScheduler.NOW) { it.id != retry.id }
        assertThat(fresh.state).isEqualTo(WorkInfo.State.ENQUEUED)
        assertThat(fresh.runAttemptCount).isEqualTo(0)
    }

    @Test
    fun thePeriodicWorkRunsEvery15MinutesWithTheSameRetryAndIsEnqueuedOnce() = runTest {
        phone.signIn()
        phone.count()
        phone.losesAnswers = true

        scheduler.keepSyncing()
        val periodic = work(SyncScheduler.PERIODIC) { true }
        scheduler.keepSyncing()

        assertThat(work(SyncScheduler.PERIODIC) { true }.id).isEqualTo(periodic.id)
        assertThat(periodic.constraints.requiredNetworkType).isEqualTo(NetworkType.CONNECTED)
        assertThat(periodic.periodicityInfo?.repeatIntervalMillis).isEqualTo(Duration.ofMinutes(15).toMillis())
        connect(periodic)
        val retry = work(SyncScheduler.PERIODIC) { it.isWaitingForRetry(1) }
        assertThat(waitOf(retry)).isEqualTo(Duration.ofSeconds(10))
    }

    /** After that the periodic work goes on, instead of waits that grow up to 5 hours. */
    @Test
    fun aRunStopsRetryingAfterSixRetriesAndKeepsTheQueue() = runTest {
        phone.signIn()
        val count = phone.count()
        phone.losesAnswers = true

        assertThat(worker(attempt = 5).doWork()).isEqualTo(ListenableWorker.Result.retry())
        assertThat(worker(attempt = 6).doWork()).isEqualTo(ListenableWorker.Result.failure())

        assertThat(phone.pendingIds()).containsExactly(count)
    }

    private fun worker(attempt: Int) = TestListenableWorkerBuilder<SyncWorker>(context)
        .setWorkerFactory(factory)
        .setRunAttemptCount(attempt)
        .build()

    /** The only work under [name], once it is as [ready] says. The worker runs on real threads. */
    private suspend fun work(name: String, ready: (WorkInfo) -> Boolean): WorkInfo {
        val works = WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(name)
        val found = withContext(Dispatchers.IO) {
            withTimeoutOrNull(WAIT_MILLIS) { works.mapNotNull { it.singleOrNull()?.takeIf(ready) }.first() }
        }
        return found ?: throw AssertionError("$name never got there: ${works.first()}")
    }

    private fun WorkInfo.isWaitingForRetry(attempts: Int) =
        state == WorkInfo.State.ENQUEUED && runAttemptCount == attempts

    private fun waitOf(work: WorkInfo): Duration = Duration.ofMillis(work.nextScheduleTimeMillis - now.toEpochMilli())

    private fun connect(work: WorkInfo) = WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(work.id)

    private companion object {
        const val WAIT_MILLIS = 5_000L
    }
}
