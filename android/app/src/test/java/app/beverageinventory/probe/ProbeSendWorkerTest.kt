package app.beverageinventory.probe

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.Constraints
import androidx.work.ListenableWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import assertk.assertThat
import assertk.assertions.isEqualTo
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

/**
 * WorkManager layer: work-testing on Robolectric, with the network edge
 * mocked by MockK. The first two tests have the shape of the outbox sender
 * tests (offline-sync.md). The third proves the test driver wiring only: it
 * builds its own request, so it checks no production scheduling. The real
 * outbox test must enqueue through production code and assert the requested
 * network constraint and the exponential backoff policy.
 */
@RunWith(AndroidJUnit4::class)
class ProbeSendWorkerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val sender = mockk<ProbeSender>()

    @Test
    fun succeedsOnlyAfterTheServerAcknowledges() = runTest {
        coEvery { sender.send() } returns Unit

        val result = buildWorker().doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        coVerify(exactly = 1) { sender.send() }
    }

    @Test
    fun retriesWhenTheNetworkFails() = runTest {
        coEvery { sender.send() } throws IOException("connection reset")

        val result = buildWorker().doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.retry())
    }

    @Test
    fun constrainedWorkRunsOnlyAfterTheTestDriverMeetsItsConstraints() {
        coEvery { sender.send() } returns Unit
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder()
                .setExecutor(SynchronousExecutor())
                .setWorkerCoroutineContext(Dispatchers.Unconfined)
                .setWorkerFactory(factory())
                .build(),
        )
        val workManager = WorkManager.getInstance(context)
        val request = OneTimeWorkRequestBuilder<ProbeSendWorker>()
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .build()

        workManager.enqueue(request).result.get()
        assertThat(workManager.getWorkInfoById(request.id).get()!!.state)
            .isEqualTo(WorkInfo.State.ENQUEUED)
        coVerify(exactly = 0) { sender.send() }

        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        assertThat(workManager.getWorkInfoById(request.id).get()!!.state)
            .isEqualTo(WorkInfo.State.SUCCEEDED)
        coVerify(exactly = 1) { sender.send() }
    }

    private fun buildWorker(): ProbeSendWorker =
        TestListenableWorkerBuilder<ProbeSendWorker>(context)
            .setWorkerFactory(factory())
            .build()

    private fun factory() = object : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker = ProbeSendWorker(appContext, workerParameters, sender)
    }
}
