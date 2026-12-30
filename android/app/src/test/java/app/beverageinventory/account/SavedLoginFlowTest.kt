package app.beverageinventory.account

import android.view.autofill.AutofillManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.InviteCheckResponse
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.testing.DatabaseUnderTheScreen
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAutofillManager

/**
 * When Android is told to offer the typed login to the password manager
 * (#137), in the real MainActivity: a commit once a login or an account
 * succeeds, and a cancel once a form is left. The dialog of the password
 * manager itself is checked by hand.
 */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class, shadows = [RecordingAutofillManager::class])
@RunWith(AndroidJUnit4::class)
class SavedLoginFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val room = DatabaseUnderTheScreen()

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    private val server = FakeAuthApi(answer = { SessionFakes.tokenResponse() }).apply {
        start = { SessionFakes.noContent() }
        confirm = { SessionFakes.tokenResponse() }
        checked = { InviteCheckResponse("new-staff") }
    }

    @BindValue
    val api: AuthApi = server

    @BindValue
    val store: DataStore<Session?> = InMemoryStore()

    @BindValue
    val database: AppDatabase = room.database

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    private val password = SessionFakes.secret()

    @Before
    fun forgetTheOtherTests() = RecordingAutofillManager.calls.clear()

    @Test
    fun aLoginIsOfferedOnlyOnceItSucceeds() {
        server.answer = { throw SessionFakes.httpError(401) }
        typeLogin()
        click("Entrar")
        compose.onNodeWithText("Usuário ou senha incorretos.").performScrollTo().assertIsDisplayed()
        assertThat(RecordingAutofillManager.calls).isEmpty()

        server.answer = { SessionFakes.tokenResponse() }
        click("Entrar")

        assertSignedInAnd("commit")
    }

    /** The account exists only after the email code: the form that leaves for it offers nothing yet. */
    @Test
    fun aNewStaffAccountIsOfferedOnceItsCodeIsConfirmed() {
        openStaffForm()
        typeAccount()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()
        assertThat(RecordingAutofillManager.calls).isEmpty()

        type("Código", "012345")
        click("Criar conta")

        assertSignedInAnd("commit")
    }

    @Test
    fun theManagersAccountIsOfferedOnceItsCodeIsConfirmed() {
        open("Criar conta de gerente")
        type("Código de instalação", "ABCD")
        typeAccount()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()
        assertThat(RecordingAutofillManager.calls).isEmpty()

        type("Código", "012345")
        click("Criar conta")

        assertSignedInAnd("commit")
    }

    /**
     * The address goes first: it is not the username, and a password manager
     * could save it as one.
     */
    @Test
    fun aNewPasswordIsOfferedWithoutTheAddressOfItsReset() {
        open("Esqueci minha senha")
        type("E-mail", "ana@example.com")
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()
        assertThat(RecordingAutofillManager.calls).containsExactly("cancel")
        RecordingAutofillManager.calls.clear()

        type("Código", "012345")
        type("Nova senha", password)
        click("Trocar senha e entrar")

        assertSignedInAnd("commit")
    }

    @Test
    fun aNewPasswordFromAnInviteIsOffered() {
        server.checked = { InviteCheckResponse("reset", "ana") }
        openStaffForm()

        type("Nova senha", password)
        click("Trocar senha e entrar")

        assertSignedInAnd("commit")
    }

    /** A typed login that goes to another screen is abandoned, or that screen would offer it. */
    @Test
    fun aLoginLeftForAnotherFormOffersNothing() {
        typeLogin()

        click("Tenho um convite")
        compose.onNodeWithText("Código do convite").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls.first()).isEqualTo("cancel")
    }

    @Test
    fun anAbandonedSignUpOffersNothing() {
        open("Criar conta de gerente")
        typeAccount()

        click("Voltar")
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls).containsExactly("cancel")
    }

    @Test
    fun anAbandonedCodeOffersNothing() {
        openStaffForm()
        typeAccount()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()

        click("Voltar ao login")
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls).containsExactly("cancel")
    }

    /** The code step of an invite has no login: nothing holds the form open for autofill after it. */
    @Test
    fun anAccountLeftForItsInviteCodeOffersNothing() {
        openStaffForm()
        typeAccount()

        click("Voltar")
        compose.onNodeWithText("Código do convite").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls.first()).isEqualTo("cancel")
    }

    @Test
    fun systemBackAbandonsTheFormToo() {
        open("Criar conta de gerente")
        typeAccount()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls).containsExactly("cancel")
    }

    /** Android commits what was typed when an activity finishes, unless it was cancelled before. */
    @Test
    fun leavingTheAppFromTheLoginOffersNothing() {
        typeLogin()

        compose.runOnUiThread { compose.activity.finish() }

        assertThat(RecordingAutofillManager.calls.first()).isEqualTo("cancel")
    }

    /** The old activity takes its fields away as it ends, which looks to Compose like an accepted form. */
    @Test
    fun turningThePhoneOffersNothing() {
        typeLogin()

        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls.first()).isEqualTo("cancel")
    }

    @Test
    fun turningThePhoneBeforeTheEmailCodeOffersNothing() {
        openStaffForm()
        typeAccount()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()

        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()

        assertThat(RecordingAutofillManager.calls.first()).isEqualTo("cancel")
    }

    private fun assertSignedInAnd(vararg calls: String) {
        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
        assertThat(RecordingAutofillManager.calls).containsExactly(*calls)
    }

    /** Opens a form from the empty login, whose own cancel is another test's. */
    private fun open(entry: String) {
        click(entry)
        compose.waitForIdle()
        RecordingAutofillManager.calls.clear()
    }

    private fun openStaffForm() {
        click("Tenho um convite")
        type("Código do convite", "ABCDEFGHIJKL")
        click("Continuar")
        compose.waitForIdle()
        RecordingAutofillManager.calls.clear()
    }

    private fun typeLogin() {
        type("Usuário", "ana")
        type("Senha", password)
    }

    private fun typeAccount() {
        type("E-mail", "ana@example.com")
        typeLogin()
    }

    private fun type(label: String, text: String) =
        compose.onNodeWithText(label).performScrollTo().performTextInput(text)

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }
}

/** Records what the app asks of Android's autofill, in order. */
@Implements(AutofillManager::class)
class RecordingAutofillManager : ShadowAutofillManager() {
    @Implementation
    protected fun commit() {
        calls += "commit"
    }

    @Implementation
    protected fun cancel() {
        calls += "cancel"
    }

    companion object {
        val calls = mutableListOf<String>()
    }
}
