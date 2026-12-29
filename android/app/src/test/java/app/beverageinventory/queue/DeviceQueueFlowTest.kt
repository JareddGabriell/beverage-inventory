package app.beverageinventory.queue

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.PullStuckEntity
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.network.NetworkModule
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.di.ClockModule
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The indicator opens the queue screen, in the real MainActivity and Hilt graph, offline (#62). */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class DeviceQueueFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    @BindValue
    val clock: Clock = SessionFakes.clock

    @BindValue
    val api: AuthApi = FakeAuthApi()

    private val session = SessionFakes.session()

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(session)

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    @After
    fun closeDatabase() = database.close()

    /** A count the server rejected and a stuck pull: the queue is empty, and yet it is not synced. */
    @Test
    fun theIndicatorOpensTheQueueWithWhatTheServerRejectedAndTheStuckPull() {
        runBlocking {
            val counts = CountRepository(database, OutboxWriter(database, clock), NetworkModule.json())
            val count = aCount(authorId = UUID.fromString(session.userId))
            counts.saveCount(count, listOf(anItem(count.id)))
            database.outboxDao().reject(database.outboxDao().pending().single().id, "NO_ITEMS")
            database.syncCursorDao().markStuck(PullStuckEntity(SessionFakes.NOW))
        }

        waitFor("Sem receber alterações")
        compose.onNodeWithText("Sem receber alterações").performClick()

        waitFor("A contagem não tem nenhum item.")
        compose.onNodeWithText("Este aparelho não está recebendo alterações").assertIsDisplayed()
        compose.onNodeWithText("${SessionFakes.USERNAME} · 14/03/2026 12:00").assertIsDisplayed()
    }

    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
}
