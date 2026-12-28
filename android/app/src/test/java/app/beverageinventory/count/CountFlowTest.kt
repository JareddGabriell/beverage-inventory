package app.beverageinventory.count

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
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
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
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
import org.junit.After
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
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    @BindValue
    val clock: Clock = SessionFakes.clock

    @BindValue
    val api: AuthApi = FakeAuthApi()

    private val session = SessionFakes.session(role = "staff")

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(session)

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    private val supplier = aSupplier(name = "Aurora")

    /** 6 units per package, minimum 10. */
    private val juice = aProduct(supplier.id, name = "Suco de uva")
    private val water = aProduct(supplier.id, name = "Água com gás")

    @Before
    fun storeTheCatalog() = runTest {
        database.supplierDao().upsert(supplier)
        listOf(juice, water).forEach { database.productDao().upsert(it) }
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun staffSavesAPartialCountAndSeesItAsTheLastOne() {
        openTheCount()
        // By name, water comes first: "Água" sorts as "Agua".
        compose.onAllNodes(hasSetTextAction() and hasText("Unidades")).onFirst().performTextInput("3")
        compose.onAllNodesWithText("+1 conjunto (6)").onFirst().performClick()
        compose.onNodeWithText("Salvar contagem").performScrollTo().performClick()
        waitFor("Salvar contagem incompleta?")
        compose.onNodeWithText("Salvar").performClick()

        waitFor("Escolha o fornecedor que você vai contar.")
        runTest {
            val saved = database.countDao().observeAll().first().single()
            assertThat(saved.count.supplierId to saved.count.authorId).isEqualTo(supplier.id to UUID.fromString(session.userId))
            assertThat(saved.items.map { it.productId to it.quantity }).containsExactly(water.id to 9)
            assertThat(database.outboxDao().pending().map { it.entityId }).containsExactly(saved.count.id)
        }

        openTheCount()
        waitFor("Última contagem: 9 un em 14/03/2026 12:00")
        waitFor("Estoque baixo: o mínimo é 10 un")
        // A new count starts empty: the one that was saved is not edited.
        compose.onNode(hasText("Salvar contagem") and !isEnabled()).performScrollTo().assertExists()
    }

    /** Both ways back ask, and the count stays until the user discards it. */
    @Test
    fun goingBackWithUnitsTypedAsksBeforeTheCountIsLost() {
        openTheCount()
        compose.onAllNodes(hasSetTextAction() and hasText("Unidades")).onFirst().performTextInput("3")

        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Descartar esta contagem?")
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNode(hasSetTextAction() and hasText("3")).assertExists()

        systemBack()
        waitFor("Descartar esta contagem?")
        compose.onNodeWithText("Descartar").performClick()

        waitFor("Escolha o fornecedor que você vai contar.")
        openTheCount()
        compose.onNode(hasSetTextAction() and hasText("3")).assertDoesNotExist()
        runTest { assertThat(database.countDao().observeAll().first()).isEmpty() }
    }

    @Test
    fun goingBackFromAnUntouchedCountDoesNotAsk() {
        openTheCount()
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Escolha o fornecedor que você vai contar.")

        openTheCount()
        systemBack()
        waitFor("Escolha o fornecedor que você vai contar.")
    }

    private fun systemBack() = compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

    private fun openTheCount() {
        val tab = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText("Contar")
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(tab).performClick()
        waitFor("Escolha o fornecedor que você vai contar.")
        waitFor("Aurora")
        // The tab of the suppliers, under this one, may have an Aurora too.
        compose.onAllNodesWithText("Aurora", substring = true).onFirst().performClick()
        waitFor("Suco de uva")
    }

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
}
