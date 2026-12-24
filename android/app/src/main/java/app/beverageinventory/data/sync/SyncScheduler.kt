package app.beverageinventory.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import dagger.Lazy
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Duration
import javax.inject.Inject

/**
 * Asks WorkManager to run the SyncWorker once there is a network. WorkManager
 * keeps what it was asked through the death of the process and a reboot.
 */
class SyncScheduler @Inject constructor(private val workManager: Lazy<WorkManager>) {

    /**
     * Syncs as soon as there is a network. It takes the place of a sync that
     * waits for its next try, which may be minutes away, and of one that is
     * running, which may have read the queue before the new change. What that
     * one already sent goes again, and the server answers duplicate.
     */
    fun syncNow() {
        workManager.get().enqueueUniqueWork(
            NOW,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<SyncWorker>().onNetwork().build(),
        )
    }

    /** Syncs every 15 minutes from now on, for what the other syncs left behind. Safe to call again. */
    fun keepSyncing() {
        workManager.get().enqueueUniquePeriodicWork(
            PERIODIC,
            ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<SyncWorker>(PERIOD).onNetwork().build(),
        )
    }

    /**
     * LANDMINE: the first retry must come well within 60 seconds. A refresh
     * whose answer was lost leaves the app with a used refresh token, which
     * the server takes again for 60 seconds only; after that it ends the
     * session (security.md). The refresh itself takes up to two tries of 10
     * seconds (SessionModule), and 10 seconds is the shortest wait of
     * WorkManager.
     *
     * LANDMINE: CONNECTED means a network with validated internet access. If
     * the hosting decision (#71) puts the server on the restaurant's LAN, the
     * queue would wait there whenever the internet is down.
     */
    private fun <B : WorkRequest.Builder<B, *>> B.onNetwork(): B =
        setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, FIRST_RETRY)

    companion object {
        /** LANDMINE: WorkManager stores these names. A renamed work would leave the old one running. */
        const val NOW = "sync-now"
        const val PERIODIC = "sync-periodic"

        private val FIRST_RETRY: Duration = Duration.ofSeconds(10)

        /** The shortest period WorkManager takes. */
        private val PERIOD: Duration = Duration.ofMinutes(15)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object WorkManagerModule {

    /**
     * LANDMINE: inject it as Lazy. The first call builds WorkManager from the
     * configuration of BeverageInventoryApplication, which needs its own
     * injected fields first.
     */
    @Provides
    fun workManager(@ApplicationContext context: Context): WorkManager = WorkManager.getInstance(context)
}
