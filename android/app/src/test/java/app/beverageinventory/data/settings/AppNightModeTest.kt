package app.beverageinventory.data.settings

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The mode Android keeps for the app, which the splash follows from API 31 on
 * (#40). Robolectric only records it; the splash itself was checked on an
 * emulator.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
// Not the application of the app, whose own watch would set the mode too.
@Config(application = Application::class)
class AppNightModeTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val android = shadowOf(context.getSystemService(UiModeManager::class.java))

    @Test
    @Config(sdk = [31, 37])
    fun androidKeepsTheChosenMode() = runTest {
        val themes = themes()
        val watch = appNightMode(themes).start()

        themes.setMode(ThemeMode.Dark)
        assertThat(android.applicationNightMode).isEqualTo(UiModeManager.MODE_NIGHT_YES)

        themes.setMode(ThemeMode.Light)
        assertThat(android.applicationNightMode).isEqualTo(UiModeManager.MODE_NIGHT_NO)
        watch.cancel()
    }

    @Test
    @Config(sdk = [31, 37])
    fun systemGivesTheModeBackToTheDevice() = runTest {
        val themes = themes()
        themes.setMode(ThemeMode.Dark)
        val watch = appNightMode(themes).start()
        assertThat(android.applicationNightMode).isEqualTo(UiModeManager.MODE_NIGHT_YES)

        themes.setMode(ThemeMode.System)

        assertThat(android.applicationNightMode).isEqualTo(UiModeManager.MODE_NIGHT_AUTO)
        watch.cancel()
    }

    /** The call does not exist there, and the activity applies the mode by itself (decided in #69). */
    @Test
    @Config(sdk = [30])
    fun beforeApi31ThereIsNothingToKeep() = runTest {
        val themes = themes()
        themes.setMode(ThemeMode.Dark)

        assertThat(appNightMode(themes).start().isCompleted).isTrue()
    }

    private fun TestScope.appNightMode(themes: ThemeRepository) =
        AppNightMode(context, themes, UnconfinedTestDispatcher(testScheduler))

    private fun TestScope.themes() = ThemeRepository(
        PreferenceDataStoreFactory.create(
            scope = backgroundScope,
            produceFile = { folder.root.resolve("settings.preferences_pb") },
        ),
    )
}
