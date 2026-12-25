package app.beverageinventory.supplier

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.datastore.core.DataStore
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

/** The supplier list and its editor in the real MainActivity and Hilt graph, offline. */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class)
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class SupplierFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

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
        compose.onNodeWithText("Editar fornecedor").assertIsDisplayed()
        waitFor("Aurora")
        compose.onNode(field("Nome")).performTextReplacement("Boreal")
        compose.onNodeWithText("Salvar").performScrollTo().performClick()

        waitForNo("Salvar")
        waitFor("Boreal")
        compose.onNodeWithText("Boreal").performClick()
        waitFor("Boreal")
        compose.onNodeWithText("Excluir fornecedor").performScrollTo().performClick()
        compose.onNodeWithText("Excluir").performClick()

        waitFor("Nenhum fornecedor ainda.")
        compose.onNodeWithText("Boreal").assertDoesNotExist()
    }

    @Test
    fun staffOnlyReadsTheList() {
        runTest { database.supplierDao().upsert(aSupplier(name = "Aurora")) }
        sessions.data.value = SessionFakes.session(role = "staff")

        waitForNo("Pedidos")
        waitFor("Aurora")
        compose.onNodeWithText("Novo fornecedor").assertDoesNotExist()
        compose.onNodeWithText("Aurora", substring = true).performClick()
        compose.onNodeWithText("Editar fornecedor").assertDoesNotExist()
    }

    private fun field(label: String) = hasSetTextAction() and hasText(label)

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) { shows(text) }

    private fun waitForNo(text: String) = compose.waitUntil(timeoutMillis = 5_000) { !shows(text) }

    private fun shows(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
}
