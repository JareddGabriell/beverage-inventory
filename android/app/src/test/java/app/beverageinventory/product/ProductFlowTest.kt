package app.beverageinventory.product

import androidx.activity.BackEventCompat
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
import assertk.assertions.isEmpty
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

/** The products of a supplier and their editor in the real MainActivity and Hilt graph, offline. */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class ProductFlowTest {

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

    @After
    fun closeDatabase() = database.close()

    private val supplier = aSupplier(name = "Aurora")

    @Test
    fun theManagerCreatesAndEditsAProduct() {
        openTheSupplier()
        compose.onNodeWithText("Novo produto").performClick()
        waitFor("Unidades por conjunto")
        compose.onNode(field("Nome")).performTextInput("Suco de uva")
        compose.onNodeWithText("Salvar").performScrollTo().performClick()
        waitFor("Escolha o tipo.")
        waitFor("Digite um número inteiro a partir de 1.")
        pickTheType("Caixa")
        compose.onNode(field("Unidades por conjunto")).performTextInput("6")
        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitForNo("Salvar")
        waitFor("Caixa com 6")
        compose.onNodeWithText("Suco de uva", substring = true).performClick()
        waitFor("Editar produto")
        waitForTheFields()
        pickTheType("Unidade")
        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitForNo("Salvar")
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasText("Suco de uva") and hasText("Unidade")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun theManagerDeletesAProductAndTheSupplierStays() {
        runTest { database.productDao().upsert(aProduct(supplier.id, name = "Suco de uva")) }
        openTheSupplier()
        waitFor("Suco de uva")
        compose.onNodeWithText("Suco de uva", substring = true).performClick()
        waitForTheFields()

        compose.onNodeWithText("Excluir produto").performScrollTo().performClick()
        compose.onNodeWithText("Excluir").performClick()

        waitFor("Nenhum produto ainda.")
        waitFor("Aurora")
    }

    /** The whole supplier went: back leads to the list of suppliers, not to the products of one that is gone. */
    @Test
    fun aProductIsNotSavedUnderASupplierDeletedOnAnotherPhone() {
        openTheSupplier()
        compose.onNodeWithText("Novo produto").performClick()
        waitFor("Unidades por conjunto")
        compose.onNode(field("Nome")).performTextInput("Suco de uva")
        pickTheType("Caixa")
        compose.onNode(field("Unidades por conjunto")).performTextInput("6")
        runTest { database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW)) }

        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitFor("O fornecedor deste produto foi excluído em outro aparelho.")
        runTest { assertThat(database.outboxDao().pending()).isEmpty() }
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Nenhum fornecedor ainda.")
    }

    /** The gesture already shows the products while the editor is still on top, so they cannot close yet. */
    @Test
    fun theBackGestureFromTheEditorLeavesTheProductsOfADeletedSupplierToo() {
        openTheSupplier()
        compose.onNodeWithText("Novo produto").performClick()
        waitForNo("Editar fornecedor")
        runTest { database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW)) }

        val back = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread { back.dispatchOnBackStarted(backEvent(progress = 0f)) }
        compose.waitForIdle()
        compose.runOnUiThread { back.dispatchOnBackProgressed(backEvent(progress = 0.5f)) }
        compose.waitForIdle()
        compose.runOnUiThread { back.onBackPressed() }

        waitFor("Nenhum fornecedor ainda.")
    }

    @Test
    fun staffOnlyReadsTheProducts() {
        runTest { database.productDao().upsert(aProduct(supplier.id, name = "Suco de uva")) }
        sessions.data.value = SessionFakes.session(role = "staff")
        waitForNo("Pedidos")

        openTheSupplier()

        waitFor("Suco de uva")
        compose.onNodeWithText("Novo produto").assertDoesNotExist()
        compose.onNodeWithText("Suco de uva", substring = true).performClick()
        compose.onNodeWithText("Editar produto").assertDoesNotExist()
    }

    private fun openTheSupplier() {
        runTest { database.supplierDao().upsert(supplier) }
        waitFor("Aurora")
        compose.onNodeWithText("Aurora", substring = true).performClick()
        waitFor("Produtos")
        waitFor("Aurora")
    }

    private fun pickTheType(name: String) {
        compose.onNode(hasText("Tipo") and hasClickAction()).performScrollTo().performClick()
        compose.onNode(hasText(name) and hasClickAction() and !hasText("Tipo")).performClick()
    }

    private fun backEvent(progress: Float) =
        BackEventCompat(touchX = 0f, touchY = 0f, progress = progress, swipeEdge = BackEventCompat.EDGE_LEFT)

    private fun field(label: String) = hasSetTextAction() and hasText(label)

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) { shows(text) }

    private fun waitForNo(text: String) = compose.waitUntil(timeoutMillis = 5_000) { !shows(text) }

    /** Until the editor has read what it edits. The text alone also shows on the screen that is moving out. */
    private fun waitForTheFields() = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodes(hasText("Salvar") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }

    private fun shows(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
}
