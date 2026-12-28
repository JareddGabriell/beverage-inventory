package app.beverageinventory

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.testing.TestListenableWorkerBuilder
import app.beverageinventory.data.sync.SyncWorker
import assertk.assertThat
import assertk.assertions.doesNotContain
import assertk.assertions.isInstanceOf
import assertk.assertions.isTrue
import dagger.hilt.internal.GeneratedComponentManagerHolder
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The application class of the manifest is the Hilt one, and it starts the
 * sync. Robolectric creates the application the manifest declares, so this
 * fails while the manifest names none (or a class without @HiltAndroidApp).
 */
@RunWith(AndroidJUnit4::class)
class ApplicationTest {

    private val application = ApplicationProvider.getApplicationContext<BeverageInventoryApplication>()

    @Test
    fun manifestApplicationHostsTheHiltComponent() {
        assertThat(application).isInstanceOf(BeverageInventoryApplication::class)
        assertThat(application).isInstanceOf(GeneratedComponentManagerHolder::class)
    }

    @Test
    fun theAppWatchesForChangesToSync() {
        assertThat(application.syncWatch.isActive).isTrue()
    }

    /** AppNightModeTest checks what the watch gives to Android. */
    @Test
    fun theAppWatchesTheThemeMode() {
        assertThat(application.nightModeWatch.isActive).isTrue()
    }

    @Test
    fun workManagerBuildsTheSyncWorkerWithTheHiltGraph() {
        val worker = TestListenableWorkerBuilder<SyncWorker>(application)
            .setWorkerFactory(application.workManagerConfiguration.workerFactory)
            .build()

        assertThat(worker).isInstanceOf(SyncWorker::class)
    }

    /** It would start WorkManager without the factory of the app, and no sync could run. */
    @Test
    fun workManagerIsNotStartedByItsOwnInitializer() {
        val startup = application.packageManager.getProviderInfo(
            android.content.ComponentName(application, "androidx.startup.InitializationProvider"),
            PackageManager.GET_META_DATA,
        )

        assertThat(startup.metaData.keySet().toList()).doesNotContain("androidx.work.WorkManagerInitializer")
    }
}
