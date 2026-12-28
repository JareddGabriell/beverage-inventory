package app.beverageinventory.supplier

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
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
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
import assertk.assertions.isNull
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

/** The supplier list and its editor in the real MainActivity and Hilt graph, offline. */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class SupplierFlowTest {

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

    @Test
    fun theManagerCreatesEditsAndDeletesASupplier() {
        waitFor("Novo fornecedor")
        compose.onNodeWithText("Novo fornecedor").performClick()
        compose.onNode(field("Nome")).performTextInput("Aurora")
        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitFor("Aurora")
        waitForNo("Salvar")
        compose.onNodeWithText("Aurora").performClick()
        openTheEditor()
        compose.onNode(field("Nome")).performTextReplacement("Boreal")
        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitForNo("Salvar")
        waitFor("Boreal")
        openTheEditor()
        compose.onNodeWithText("Excluir fornecedor").performScrollTo().performClick()
        compose.onNodeWithText("Excluir").performClick()

        waitFor("Nenhum fornecedor ainda.")
        compose.onNodeWithText("Boreal").assertDoesNotExist()
    }

    /** Regression test for #64: the delete arrives by the pull while the editor is open. */
    @Test
    fun aSupplierDeletedOnAnotherPhoneIsNotBroughtBackByTheEditor() {
        // A number that SupplierRules takes: the editor would refuse to save the one of the fixture.
        val supplier = aSupplier(name = "Aurora").copy(whatsapp = "5511900000000")
        runTest { database.supplierDao().upsert(supplier) }
        waitFor("Aurora")
        compose.onNodeWithText("Aurora", substring = true).performClick()
        openTheEditor()
        runTest { database.supplierDao().upsert(supplier.copy(deletedAt = SessionFakes.NOW)) }

        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitFor("Este fornecedor foi excluído em outro aparelho.")
        runTest {
            assertThat(database.supplierDao().find(supplier.id)).isNull()
            assertThat(database.outboxDao().pending()).isEmpty()
        }
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Nenhum fornecedor ainda.")
    }

    @Test
    fun staffOnlyReadsTheList() {
        runTest { database.supplierDao().upsert(aSupplier(name = "Aurora")) }
        sessions.data.value = SessionFakes.session(role = "staff")

        waitForNo("Pedidos")
        waitFor("Aurora")
        compose.onNodeWithText("Novo fornecedor").assertDoesNotExist()
        compose.onNodeWithText("Aurora", substring = true).performClick()
        waitFor("Nenhum produto ainda. O cadastro é feito pelo gerente.")
        compose.onNodeWithText("Editar fornecedor").assertDoesNotExist()
        compose.onNodeWithText("Novo produto").assertDoesNotExist()
    }

    /** From the products of the supplier. */
    private fun openTheEditor() {
        waitFor("Novo produto")
        compose.onNodeWithText("Editar fornecedor").performClick()
        waitForTheFields()
    }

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
