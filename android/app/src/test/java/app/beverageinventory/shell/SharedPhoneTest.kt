package app.beverageinventory.shell

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.compose.ui.test.assertIsSelected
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
import app.beverageinventory.data.staff.FakeStaffApi
import app.beverageinventory.data.staff.StaffApi
import app.beverageinventory.data.staff.StaffModule
import app.beverageinventory.di.ClockModule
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

/** The phone passes from the manager to staff: the next user starts on the first tab, with nothing of the last one. */
@HiltAndroidTest
@UninstallModules(
    SessionModule::class,
    DatabaseModule::class,
    ClockModule::class,
    StaffModule::class,
    SettingsDataStoreModule::class,
)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class SharedPhoneTest {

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

    private val sessions = InMemoryStore(SessionFakes.session(role = "manager"))

    @BindValue
    val store: DataStore<Session?> = sessions

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    @BindValue
    val staffApi: StaffApi = FakeStaffApi().apply {
        listed = { listOf(FakeStaffApi.bruno) }
        invited = { FakeStaffApi.invite }
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun afterASignOutTheNextUserStartsOnTheFirstTab() {
        openStaffManagement()

        sessions.data.value = null
        waitFor("Entrar")
        sessions.data.value = SessionFakes.session()

        waitFor("Fornecedores")
        compose.onNodeWithText("Fornecedores").assertIsSelected()
    }

    /** The code of an invite is a secret of the manager (#68). */
    @Test
    fun anOpenInviteDoesNotReachTheNextUser() {
        openStaffManagement()
        compose.onNodeWithText("Novo convite").performClick()
        waitFor(FakeStaffApi.CODE)

        sessions.data.value = null
        waitFor("Entrar")
        sessions.data.value = SessionFakes.session()

        waitFor("Fornecedores")
        compose.onNodeWithText(FakeStaffApi.CODE).assertDoesNotExist()
    }

    /** Android keeps the saved state of the manager's screens, and restores it for whoever signs in first. */
    @Test
    fun aSessionThatEndsWhileTheAppIsClosedLeavesNoScreenToTheNextUser() {
        openStaffManagement()

        compose.activityRule.scenario.onActivity { activity ->
            // Without its ViewModels, the new activity has only the saved state, as in a new process.
            activity.viewModelStore.clear()
            activity.application.registerActivityLifecycleCallbacks(OnDestroyed { sessions.data.value = null })
        }
        compose.activityRule.scenario.recreate()
        waitFor("Entrar")
        sessions.data.value = SessionFakes.session()

        waitFor("Fornecedores")
        compose.onNodeWithText("Fornecedores").assertIsSelected()
    }

    /** The session can end under the warning: the sync got a 401 and the server refused the refresh. */
    @Test
    fun theSignOutWarningOfOneUserDoesNotReachTheNext() {
        runTest { database.outboxDao().insert(anOutboxEntry()) }
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Sair").performClick()
        waitFor("Sair com itens pendentes?")

        sessions.data.value = null
        waitFor("Entrar")
        sessions.data.value = SessionFakes.session()

        waitFor("Fornecedores")
        compose.onNodeWithText("Sair com itens pendentes?").assertDoesNotExist()
    }

    private fun openStaffManagement() {
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Conta").performClick()
        compose.onNodeWithText("Gerenciar equipe").performClick()
        waitFor("Bruno Lima")
    }

    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }

    private class OnDestroyed(private val action: () -> Unit) : Application.ActivityLifecycleCallbacks {
        override fun onActivityDestroyed(activity: Activity) {
            activity.application.unregisterActivityLifecycleCallbacks(this)
            action()
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }
}
