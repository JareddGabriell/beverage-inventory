package app.beverageinventory.account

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
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.InviteCheckResponse
import app.beverageinventory.data.session.InviteCodeRequest
import app.beverageinventory.data.session.RedeemInviteRequest
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * "Tenho um convite" from the login to the signed-in app, in the real
 * MainActivity and Hilt graph. Only the server and the session file are
 * replaced.
 */
@HiltAndroidTest
@UninstallModules(SessionModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class InviteFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val server = FakeAuthApi().apply {
        checked = { InviteCheckResponse("new-staff") }
        confirm = { SessionFakes.tokenResponse(role = "staff") }
    }

    @BindValue
    val api: AuthApi = server

    @BindValue
    val store: DataStore<Session?> = InMemoryStore()

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    private val password = SessionFakes.secret()

    @Test
    fun aNewStaffInviteEndsSignedIn() {
        enterCode()

        type("Nome", "Ana Souza")
        type("Usuário", "ana")
        type("Senha", password)
        click("Criar conta e entrar")

        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
        assertThat(server.inviteChecks).containsExactly(InviteCodeRequest(CODE))
        val sent = server.inviteRedeems.single()
        assertThat(sent).isEqualTo(RedeemInviteRequest(CODE, password, sent.id, "Ana Souza", "ana"))
    }

    @Test
    fun aResetInviteEndsSignedIn() {
        server.checked = { InviteCheckResponse("reset", "ana") }
        enterCode()

        type("Nova senha", password)
        click("Trocar senha e entrar")

        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
        assertThat(server.inviteRedeems).containsExactly(RedeemInviteRequest(CODE, password))
    }

    /** The system back of the second step returns to the code, not to the login. */
    @Test
    fun systemBackFromTheSecondStepReturnsToTheCode() {
        enterCode()
        compose.onNodeWithText("Criar sua conta").performScrollTo().assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithText("ABCD-EFGH-IJKL").performScrollTo().assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    private fun enterCode() {
        click("Tenho um convite")
        type("Código do convite", "abcd-efgh-ijkl")
        click("Continuar")
    }

    private fun type(label: String, text: String) =
        compose.onNodeWithText(label).performScrollTo().performTextInput(text)

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    private companion object {
        /** An invented invite code. */
        const val CODE = "ABCDEFGHIJKL"
    }
}
