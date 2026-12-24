package app.beverageinventory.account

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.PasswordResetConfirmRequest
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.session.SignUpConfirmRequest
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The sign-up and the password reset from the login to the signed-in app, in
 * the real MainActivity and Hilt graph. Only the server and the session file
 * are replaced.
 */
@HiltAndroidTest
@UninstallModules(SessionModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class ManagerAccountFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private val server = FakeAuthApi().apply {
        start = { SessionFakes.noContent() }
        confirm = { SessionFakes.tokenResponse(role = "manager") }
    }

    @BindValue
    val api: AuthApi = server

    @BindValue
    val store: DataStore<Session?> = InMemoryStore()

    private val password = SessionFakes.secret()

    @Test
    fun theSignUpEndsSignedIn() {
        fillSignUp()

        click("Continuar")
        type("Código", "012345")
        click("Criar conta")

        compose.onNodeWithText("Olá, ${SessionFakes.NAME}").assertIsDisplayed()
        assertThat(server.signUpConfirms).containsExactly(SignUpConfirmRequest(server.signUpStarts.single().id, "012345"))
    }

    /** The manager leaves the app to read the email, and Android may end its process meanwhile. */
    @Test
    fun theCodeScreenIsRestoredWithItsSignUp() {
        fillSignUp()
        click("Continuar")

        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()

        // Without its ViewModels, the new activity has only the saved state, as in a new process.
        compose.activityRule.scenario.onActivity { it.viewModelStore.clear() }
        compose.activityRule.scenario.recreate()

        compose.onNodeWithText("ana@example.com", substring = true).performScrollTo().assertIsDisplayed()
        type("Código", "012345")
        click("Criar conta")
        assertThat(server.signUpConfirms.single().id).isEqualTo(server.signUpStarts.single().id)
    }

    @Test
    fun askingForAnotherCodeGoesBackToTheFilledForm() {
        fillSignUp()
        click("Continuar")

        click("Pedir outro código")

        compose.onNodeWithText("ana@example.com").performScrollTo().assertIsDisplayed()
        click("Continuar")
        compose.onNodeWithText("Confira seu e-mail").performScrollTo().assertIsDisplayed()
        assertThat(server.signUpStarts.size).isEqualTo(2)
    }

    @Test
    fun aClosedSignUpLeadsBackToTheLogin() {
        server.confirm = { throw SessionFakes.httpError(409) }
        fillSignUp()
        click("Continuar")
        type("Código", "012345")
        click("Criar conta")
        compose.onNodeWithText("Já existe um gerente cadastrado.", substring = true).performScrollTo().assertIsDisplayed()

        click("Voltar ao login")

        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun thePasswordResetEndsSignedIn() {
        click("Esqueci minha senha")
        type("E-mail", "ana@example.com")

        click("Continuar")
        type("Código", "012345")
        type("Nova senha", password)
        click("Trocar senha e entrar")

        compose.onNodeWithText("Olá, ${SessionFakes.NAME}").assertIsDisplayed()
        assertThat(server.resetConfirms)
            .containsExactly(PasswordResetConfirmRequest("ana@example.com", "012345", password))
    }

    /** The leaving screen can still be tapped during its exit animation. */
    @Test
    fun aDoubleTapOnBackLeavesOneScreenOnly() {
        click("Criar conta de gerente")
        compose.onNodeWithText("Voltar").performScrollTo()
        compose.mainClock.autoAdvance = false
        val back = compose.onNodeWithText("Voltar")

        back.performClick()
        compose.mainClock.advanceTimeByFrame()
        back.performClick()

        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aDoubleTapOnALoginEntryOpensOneScreen() {
        compose.onNodeWithText("Esqueci minha senha").performScrollTo()
        compose.mainClock.autoAdvance = false
        val entry = compose.onNodeWithText("Esqueci minha senha")

        entry.performClick()
        compose.mainClock.advanceTimeByFrame()
        entry.performClick()

        compose.mainClock.autoAdvance = true
        click("Voltar")
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aDoubleTapOnAnotherCodeKeepsTheForm() {
        fillSignUp()
        click("Continuar")
        compose.onNodeWithText("Pedir outro código").performScrollTo()
        compose.mainClock.autoAdvance = false
        val anotherCode = compose.onNodeWithText("Pedir outro código")

        anotherCode.performClick()
        compose.mainClock.advanceTimeByFrame()
        anotherCode.performClick()

        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("ana@example.com").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aCodeSentAfterTheManagerLeftOpensNoScreen() {
        val answered = CompletableDeferred<Unit>()
        server.start = {
            answered.await()
            SessionFakes.noContent()
        }
        click("Esqueci minha senha")
        type("E-mail", "ana@example.com")
        click("Continuar")
        compose.onNodeWithText("Voltar").performScrollTo()
        compose.mainClock.autoAdvance = false

        compose.onNodeWithText("Voltar").performClick()
        compose.mainClock.advanceTimeByFrame()
        compose.runOnUiThread { answered.complete(Unit) }
        compose.mainClock.advanceTimeByFrame()

        compose.mainClock.autoAdvance = true
        compose.onNodeWithText("Entrar").performScrollTo().assertIsDisplayed()
    }

    private fun fillSignUp() {
        click("Criar conta de gerente")
        type("Código de instalação", "ABCD")
        type("Nome", "Ana")
        type("E-mail", "ana@example.com")
        type("Usuário", "ana")
        type("Senha", password)
    }

    private fun type(label: String, text: String) =
        compose.onNodeWithText(label).performScrollTo().performTextInput(text)

    private fun click(text: String) {
        compose.onNodeWithText(text).performScrollTo().performClick()
    }

    private class InMemoryStore : DataStore<Session?> {
        override val data = MutableStateFlow<Session?>(null)

        override suspend fun updateData(transform: suspend (t: Session?) -> Session?): Session? =
            transform(data.value).also { data.value = it }
    }
}
