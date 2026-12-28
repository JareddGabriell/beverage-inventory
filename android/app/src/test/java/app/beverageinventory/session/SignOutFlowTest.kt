package app.beverageinventory.session

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.anOutboxEntry
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.di.ClockModule
import assertk.assertThat
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Signing out from the account panel, in the real MainActivity and Hilt graph.
 * Only the server, the clock, the session file and the database file are replaced.
 */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class SignOutFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /** The session of the fakes is good at this time. */
    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    @BindValue
    val clock: Clock = SessionFakes.clock

    @BindValue
    val api: AuthApi = FakeAuthApi()

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(SessionFakes.session())

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    @After
    fun closeDatabase() = database.close()

    @Test
    fun withNothingToSendTheLoginShowsAtOnce() {
        chooseSignOut()

        waitFor("Entrar")
        compose.onNodeWithText("Sair com itens pendentes?").assertDoesNotExist()
    }

    @Test
    fun withItemsToSendTheWarningComesFirst() {
        queueItems(2)

        chooseSignOut()

        waitFor("Sair com itens pendentes?")
        compose.onNodeWithText("2 itens ainda não foram enviados.", substring = true).assertIsDisplayed()
    }

    @Test
    fun cancellingTheWarningKeepsTheUserSignedIn() {
        queueItems(1)
        chooseSignOut()
        waitFor("Sair com itens pendentes?")

        compose.onNodeWithText("Cancelar").performClick()

        compose.onNodeWithText("Sair com itens pendentes?").assertDoesNotExist()
        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
    }

    @Test
    fun confirmingTheWarningShowsTheLoginAndKeepsTheQueue() {
        val queued = queueItems(2)
        chooseSignOut()
        waitFor("Sair com itens pendentes?")

        compose.onNode(hasText("Sair") and hasAnyAncestor(isDialog())).performClick()

        waitFor("Entrar")
        assertThat(queue()).isEqualTo(queued)
    }

    private fun chooseSignOut() {
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Sair").performClick()
    }

    private fun queueItems(count: Int): List<OutboxEntryEntity> {
        runTest { repeat(count) { database.outboxDao().insert(anOutboxEntry()) } }
        return queue()
    }

    private fun queue(): List<OutboxEntryEntity> {
        var entries = emptyList<OutboxEntryEntity>()
        runTest { entries = database.outboxDao().pending() }
        return entries
    }

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
}
