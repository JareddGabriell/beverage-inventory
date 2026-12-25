package app.beverageinventory.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import javax.inject.Inject
import javax.inject.Provider

/**
 * Sends the outbox in the background, then pulls the server's changes, and
 * tries again when either did not finish. After [MAX_RETRIES], about 10 minutes, it leaves the
 * queue to the next periodic run: the wait doubles each time, up to 5 hours.
 *
 * LANDMINE: WorkManager stores the name of this class with the work it keeps.
 * Renaming or moving it makes the work queued by an older build fail; the app
 * then syncs again only once it is opened.
 */
class SyncWorker(
    context: Context,
    params: WorkerParameters,
    private val sender: OutboxSender,
    private val puller: ChangePuller,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val sent = sender.send()
        val pulled = puller.pull()
        return when {
            sent == SendResult.Done && pulled == PullResult.Done -> Result.success()
            runAttemptCount < MAX_RETRIES -> Result.retry()
            else -> Result.failure()
        }
    }

    private companion object {
        const val MAX_RETRIES = 6
    }
}

/** Builds the app's worker with its Hilt dependencies. */
class SyncWorkerFactory @Inject constructor(
    private val sender: Provider<OutboxSender>,
    private val puller: Provider<ChangePuller>,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = when (workerClassName) {
        SyncWorker::class.java.name -> SyncWorker(appContext, workerParameters, sender.get(), puller.get())
        // A worker of a library: WorkManager builds it.
        else -> null
    }
}
