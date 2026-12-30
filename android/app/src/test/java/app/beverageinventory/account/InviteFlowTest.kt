package app.beverageinventory.account

import android.os.Bundle
import android.os.Parcel
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import app.beverageinventory.data.session.SignUpConfirmRequest
import app.beverageinventory.data.session.StaffSignUpRequest
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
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
        start = { SessionFakes.noContent() }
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
    fun aNewStaffInviteEndsSignedInAfterTheEmailCode() {
        fillNewStaff()

        click("Continuar")
        compose.onNodeWithText("ana@example.com", substring = true).performScrollTo().assertIsDisplayed()
        type("Código", "012345")
        click("Criar conta")

        compose.onNodeWithText("Fornecedores").assertIsDisplayed()
        assertThat(server.inviteChecks).containsExactly(InviteCodeRequest(CODE))
        val sent = server.staffSignUpStarts.single()
        assertThat(sent).isEqualTo(StaffSignUpRequest(CODE, sent.id, "ana", "ana@example.com", password))
        assertThat(server.staffSignUpConfirms).containsExactly(SignUpConfirmRequest(sent.id, "012345"))
    }

    /** The staff member leaves the app to read the email, and Android may end its process meanwhile. */
    @Test
    fun theCodeScreenIsRestoredWithItsSignUp() {
        fillNewStaff()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()

        // Without its ViewModels, the new activity has only the saved state, as in a new process.
        compose.activityRule.scenario.onActivity { it.viewModelStore.clear() }
        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("ana@example.com", substring = true).performScrollTo().assertIsDisplayed()
        type("Código", "012345")
        click("Criar conta")
        assertThat(server.staffSignUpConfirms.single().id).isEqualTo(server.staffSignUpStarts.single().id)
    }

    @Test
    fun theSavedStateOfTheFormHasNeitherTheInviteCodeNorThePassword() {
        fillNewStaff()

        val saved = savedState()

        assertThat("InviteKey" in saved).isTrue()
        assertThat(CODE in saved).isFalse()
        assertThat(password in saved).isFalse()
    }

    /** The email is there, in the key of the back stack, so the screen can say where the code went. */
    @Test
    fun theSavedStateOfTheCodeScreenHasNeitherTheInviteCodeNorThePassword() {
        fillNewStaff()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()

        val saved = savedState()

        assertThat("ana@example.com" in saved).isTrue()
        assertThat(CODE in saved).isFalse()
        assertThat(password in saved).isFalse()
    }

    /** A mistyped email can be fixed: the form is still filled, and the invite is still good. */
    @Test
    fun askingForAnotherCodeGoesBackToTheFilledForm() {
        fillNewStaff()
        click("Continuar")

        click("Pedir outro código")

        compose.onNodeWithText("ana@example.com").performScrollTo().assertIsDisplayed()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()
        val (first, second) = server.staffSignUpStarts
        assertThat(second).isEqualTo(first)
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

    private fun fillNewStaff() {
        enterCode()
        type("E-mail", "ana@example.com")
        type("Usuário", "ana")
        type("Senha", password)
    }

    /**
     * What Android would keep of the activity if it ended the process now, as
     * the bytes it writes. The activity counts as stopped afterwards, so this
     * is the last step of a test.
     */
    private fun savedState(): String {
        val bundle = Bundle()
        compose.runOnUiThread { InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(compose.activity, bundle) }
        val parcel = Parcel.obtain()
        try {
            parcel.writeBundle(bundle)
            // Strings are UTF-16 or UTF-8 in a parcel: without the zero bytes, ASCII text reads the same in both.
            return parcel.marshall().filter { it.toInt() != 0 }.toByteArray().toString(Charsets.ISO_8859_1)
        } finally {
            parcel.recycle()
        }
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
