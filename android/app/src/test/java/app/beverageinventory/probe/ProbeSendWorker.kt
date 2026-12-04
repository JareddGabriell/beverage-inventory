package app.beverageinventory.probe

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import java.io.IOException

/** The network edge of the probe worker. Tests replace it with a MockK mock. */
fun interface ProbeSender {
    suspend fun send()
}

/**
 * Test-only worker with part of the contract of the future outbox sender
 * (offline-sync.md): success only when the server acknowledges, and a network
 * failure is retried, never dropped. It proves the work-testing wiring until
 * the app has its own worker.
 */
class ProbeSendWorker(
    context: Context,
    params: WorkerParameters,
    private val sender: ProbeSender,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        try {
            sender.send()
            Result.success()
        } catch (_: IOException) {
            Result.retry()
        }
}
