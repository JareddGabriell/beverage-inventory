package app.beverageinventory.count

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.InMemorySettings
import app.beverageinventory.data.settings.SettingsDataStoreModule
import app.beverageinventory.di.ClockModule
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
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A count in the real MainActivity and Hilt graph, offline. */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
@RunWith(AndroidJUnit4::class)
class CountFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val room = DatabaseUnderTheScreen()

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    @BindValue
    val clock: Clock = SessionFakes.clock

    @BindValue
    val api: AuthApi = FakeAuthApi()

    private val session = SessionFakes.session(role = "staff")

    private val sessions = InMemoryStore(session)

    @BindValue
    val store: DataStore<Session?> = sessions

    @BindValue
    val database: AppDatabase = room.database

    private val supplier = aSupplier(name = "Aurora")

    private val another = aSupplier(name = "Boreal")

    /** Bundles of 6 units, from one supplier each. */
    private val juice = aProduct(supplier.id, name = "Suco de uva")
    private val water = aProduct(another.id, name = "Água com gás")

    @Before
    fun storeTheCatalog() = runTest {
        listOf(supplier, another).forEach { database.supplierDao().upsert(it) }
        listOf(juice, water).forEach { database.productDao().upsert(it) }
    }

    @Test
    fun staffFinalizesAPartialCountAndSeesItAsTheLastOne() {
        openTheCount()
        // By name, water comes first: "Água" sorts as "Agua".
        units().onFirst().performTextInput("3")
        compose.onAllNodesWithText("+1 fardo (6)").onFirst().performClick()
        compose.onNodeWithText("Finalizar contagem").performScrollTo().performClick()
        waitFor("Finalizar contagem incompleta?")
        compose.onNodeWithText("Finalizar").performClick()

        waitFor("Contagem finalizada.")
        runTest {
            val saved = database.countDao().observeAll().first().single()
            assertThat(saved.count.authorId).isEqualTo(UUID.fromString(session.userId))
            assertThat(saved.items.map { it.productId to it.quantity }).containsExactly(water.id to 9)
            assertThat(database.outboxDao().pending().map { it.entityId }).containsExactly(saved.count.id)
        }

        waitFor("Última contagem: 9 un em 14/03/2026 12:00")
        // A new count starts empty: the report is not in it.
        // The list went back to its first product, and the button below the last one may not be composed yet.
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Finalizar contagem"))
        compose.onNode(hasText("Finalizar contagem") and !isEnabled()).assertExists()
        systemBack()
        tab("Fornecedores").assertIsSelected()
    }

    /** The tab, the opened screens and the account can all be left: the draft waits, and nothing asks. */
    @Test
    fun leavingTheTabKeepsTheDraft() {
        openTheCount()
        units().onFirst().performTextInput("3")

        systemBack()
        tab("Fornecedores").assertIsSelected()
        compose.onNodeWithText("Descartar esta contagem?").assertDoesNotExist()

        openTheCount()
        compose.onNode(hasSetTextAction() and hasText("3")).assertExists()
        compose.onNodeWithText("Em andamento desde 14/03/2026 12:00").assertExists()
    }

    @Test
    fun theDraftIsDiscardedOnItsScreen() {
        openTheCount()
        units().onFirst().performTextInput("3")
        waitFor("Em andamento desde")

        compose.onNodeWithText("Descartar").performClick()
        waitFor("Descartar esta contagem?")
        compose.onNode(hasText("Descartar") and hasAnyAncestor(isDialog())).performClick()

        waitFor("Nenhuma contagem em andamento.")
        tab("Contar").assertIsSelected()
        compose.onNode(hasSetTextAction() and hasText("3")).assertDoesNotExist()
        runTest { assertThat(database.countDao().observeAll().first()).isEmpty() }
    }

    /** Without its ViewModels and its saved state, the new activity has only Room, as after a restart of the phone. */
    @Test
    fun theDraftSurvivesTheEndOfTheProcess() {
        openTheCount()
        units().onFirst().performTextInput("3")
        tab("Histórico").performClick()

        compose.activityRule.scenario.onActivity { it.viewModelStore.clear() }
        compose.activityRule.scenario.recreate()

        waitFor("Histórico")
        openTheCount()
        compose.onNode(hasSetTextAction() and hasText("3")).assertExists()
    }

    /** On a shared phone nobody sees the draft of someone else, and its author finds it again. */
    @Test
    fun signingOutKeepsTheDraftForItsAuthorOnly() {
        openTheCount()
        units().onFirst().performTextInput("3")

        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Sair").performClick()
        waitFor("Entrar")
        sessions.data.value = SessionFakes.session(role = "staff")
        openTheCount()
        compose.onNode(hasSetTextAction() and hasText("3")).assertDoesNotExist()
        compose.onNodeWithText("Nenhuma contagem em andamento.").assertExists()

        sessions.data.value = null
        waitFor("Entrar")
        sessions.data.value = session
        openTheCount()
        compose.onNode(hasSetTextAction() and hasText("3")).assertExists()
    }

    private fun systemBack() {
        // Unlike a tap of the rule, this does not wait for what was typed to reach the back handlers.
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun units() = compose.onAllNodes(hasSetTextAction() and hasText("Unidades"))

    private fun tab(label: String) =
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText(label))

    /** The tab opens the count at once: no supplier is picked. */
    private fun openTheCount() {
        waitFor("Contar")
        tab("Contar").performClick()
        waitFor("Suco de uva")
    }

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
}
