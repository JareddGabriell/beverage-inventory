package app.beverageinventory.staff

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.data.staff.CreateInviteRequest
import app.beverageinventory.data.staff.FakeStaffApi
import app.beverageinventory.data.staff.StaffApi
import app.beverageinventory.data.staff.StaffModule
import app.beverageinventory.di.ClockModule
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isNotNull
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/** The staff management from Conta, in the real MainActivity and Hilt graph. Only the server is replaced (#68). */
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
class StaffFlowTest {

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

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(SessionFakes.session(role = "manager"))

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    private val server = FakeStaffApi().apply {
        listed = { listOf(FakeStaffApi.bruno) }
        invited = { FakeStaffApi.invite }
        deactivated = { SessionFakes.noContent() }
    }

    @BindValue
    val staffApi: StaffApi = server

    @After
    fun closeDatabase() = database.close()

    @Test
    fun theManagerSharesANewStaffInvite() {
        openStaffManagement()
        waitFor("Bruno Lima")

        compose.onNodeWithText("Novo convite").performClick()
        waitFor("ABCD-EFGH-IJKL")
        compose.onNodeWithText("Compartilhar").performClick()

        val chooser = shadowOf(compose.activity).nextStartedActivity
        assertThat(chooser).isNotNull()
        assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
        val sent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)
        assertThat(sent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()).contains("ABCD-EFGH-IJKL")
        // The invite stays, so it can be shared again when the chooser was closed by mistake.
        compose.onNodeWithText("ABCD-EFGH-IJKL").assertIsDisplayed()
        compose.onNodeWithText("Fechar").performClick()
        waitForNo("ABCD-EFGH-IJKL")
        assertThat(server.invites).containsExactly(CreateInviteRequest())
    }

    @Test
    fun theManagerDeactivatesAMember() {
        openStaffManagement()
        waitFor("Bruno Lima")

        compose.onNodeWithContentDescription("Opções de Bruno Lima").performClick()
        compose.onNodeWithText("Desativar acesso").performClick()
        compose.onNodeWithText("Desativar").performClick()

        waitFor("bruno.lima · Acesso desativado")
        assertThat(server.deactivations).containsExactly(FakeStaffApi.bruno.id)
    }

    /** Leaving would hide a failure: the member would keep an access the manager believes is gone. */
    @Test
    fun aDeactivationOnItsWayKeepsTheManagerOnTheScreenToSeeHowItEnds() {
        val answered = CompletableDeferred<Unit>()
        server.deactivated = {
            answered.await()
            throw IOException("offline")
        }
        openStaffManagement()
        waitFor("Bruno Lima")
        compose.onNodeWithContentDescription("Opções de Bruno Lima").performClick()
        compose.onNodeWithText("Desativar acesso").performClick()
        compose.onNodeWithText("Desativar").performClick()

        compose.onNodeWithContentDescription("Voltar").performClick()
        compose.runOnUiThread { answered.complete(Unit) }

        waitFor("Sem conexão.")
        compose.onNodeWithText("bruno.lima · Acesso ativo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Tema")
    }

    /** One back too many out of the share sheet: the server does not show the code again. */
    @Test
    fun theSystemBackDoesNotCloseTheInvite() {
        openStaffManagement()
        waitFor("Bruno Lima")
        compose.onNodeWithText("Novo convite").performClick()
        waitFor("ABCD-EFGH-IJKL")

        @Suppress("DEPRECATION")
        compose.runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }

        compose.onNodeWithText("ABCD-EFGH-IJKL").assertIsDisplayed()
    }

    @Test
    fun aMemberWhoJoinedMeanwhileShowsWhenTheManagerComesBack() {
        server.listed = { emptyList() }
        openStaffManagement()
        waitFor("Ninguém na equipe ainda.")
        server.listed = { listOf(FakeStaffApi.bruno) }

        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        waitFor("Bruno Lima")
    }

    @Test
    fun offlineTheManagerReadsThatItNeedsAConnection() {
        server.listed = { throw IOException("offline") }
        openStaffManagement()

        waitFor("Sem conexão. Para gerenciar a equipe, este aparelho precisa de internet.")
        server.listed = { listOf(FakeStaffApi.bruno) }
        compose.onNodeWithText("Tentar de novo").performClick()

        waitFor("Bruno Lima")
    }

    private fun openStaffManagement() {
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Conta").performClick()
        compose.onNodeWithText("Gerenciar equipe").performClick()
    }

    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) { shows(text) }

    private fun waitForNo(text: String) = compose.waitUntil(timeoutMillis = 5_000) { !shows(text) }

    private fun shows(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
}
