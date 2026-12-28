package app.beverageinventory

import android.app.Application
import androidx.work.Configuration
import app.beverageinventory.data.settings.AppNightMode
import app.beverageinventory.data.sync.SyncTrigger
import app.beverageinventory.data.sync.SyncWorkerFactory
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.Job

/**
 * Hosts the Hilt application component, configures WorkManager, starts the
 * sync and gives the theme mode to Android.
 *
 * LANDMINE: WorkManager reads its configuration from here on its first use
 * because the manifest removes its own initializer. With that one back,
 * WorkManager would start without SyncWorkerFactory, and no sync could run.
 */
@HiltAndroidApp
class BeverageInventoryApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: SyncWorkerFactory

    @Inject
    lateinit var syncTrigger: SyncTrigger

    /** Asks for a sync on every change, for as long as the process lives. */
    lateinit var syncWatch: Job
        private set

    @Inject
    lateinit var appNightMode: AppNightMode

    /** Gives every change of the theme mode to Android, for as long as the process lives. */
    lateinit var nightModeWatch: Job
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        syncWatch = syncTrigger.start()
        nightModeWatch = appNightMode.start()
    }
}
