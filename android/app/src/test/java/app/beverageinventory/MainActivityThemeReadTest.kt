package app.beverageinventory

import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.di.ClockModule
import assertk.assertThat
import assertk.assertions.isFalse
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The session can be read before the theme setting. Before API 31 the app
 * would then open in the mode of the system and change a moment later (#69).
 */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class, sdk = [30])
@RunWith(AndroidJUnit4::class)
class MainActivityThemeReadTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val clock: Clock = SessionFakes.clock

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    @BindValue
    val api: AuthApi = FakeAuthApi()

    @BindValue
    val sessions: DataStore<Session?> = InMemoryStore(SessionFakes.session())

    private val slow = SlowSettings()

    @BindValue
    val settings: DataStore<Preferences> = slow

    @After
    fun closeDatabase() = database.close()

    @Test
    fun theAppShowsOnlyOnceTheThemeIsKnown() {
        compose.waitForIdle()
        assertThat(theAppShows()).isFalse()

        slow.read.value = emptyPreferences()

        compose.waitUntil(timeoutMillis = 5_000) { theAppShows() }
    }

    private fun theAppShows() =
        compose.onAllNodesWithContentDescription("Painel da conta").fetchSemanticsNodes().isNotEmpty()

    /** Answers when the test says so. */
    private class SlowSettings : DataStore<Preferences> {
        val read = MutableStateFlow<Preferences?>(null)

        override val data: Flow<Preferences> = read.filterNotNull()

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            error("nothing is written here")
    }
}
