package app.beverageinventory.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.di.DispatchersModule
import app.beverageinventory.di.IoDispatcher
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThan
import assertk.assertions.isSameInstanceAs
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The settings DataStore of the Hilt graph. DataStore allows one active
 * instance per file (a second one on the same file fails at runtime), and its
 * work runs on the injected IO dispatcher, which this test replaces with one
 * on the runTest scheduler.
 */
@HiltAndroidTest
@UninstallModules(DispatchersModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class SettingsDataStoreModuleTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    private val scheduler = TestCoroutineScheduler()
    private val countingDispatcher = CountingDispatcher(StandardTestDispatcher(scheduler))

    @BindValue
    @JvmField
    @IoDispatcher
    val ioDispatcher: CoroutineDispatcher = countingDispatcher

    @Inject
    lateinit var first: DataStore<Preferences>

    @Inject
    lateinit var second: DataStore<Preferences>

    @Before
    fun setUp() {
        hilt.inject()
    }

    @Test
    fun theWholeAppSharesOneSettingsDataStore() {
        assertThat(second).isSameInstanceAs(first)
    }

    @Test
    fun dataStoreWorksOnTheInjectedIoDispatcher() = runTest(scheduler) {
        val key = stringPreferencesKey("probe")

        first.edit { it[key] = "written" }

        assertThat(first.data.first()[key]).isEqualTo("written")
        assertThat(countingDispatcher.dispatches.get()).isGreaterThan(0)
    }

    /** The theme is read at every start (#69): a damaged file must not close the app each time it opens. */
    @Test
    fun aDamagedFileStartsAgainWithoutSettings() = runTest(scheduler) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.preferencesDataStoreFile("settings").apply { parentFile?.mkdirs() }.writeText("not a settings file")

        assertThat(runCatching { first.data.first() }.getOrNull()).isEqualTo(emptyPreferences())
    }

    private class CountingDispatcher(private val delegate: CoroutineDispatcher) : CoroutineDispatcher() {
        val dispatches = AtomicInteger()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatches.incrementAndGet()
            delegate.dispatch(context, block)
        }
    }
}
