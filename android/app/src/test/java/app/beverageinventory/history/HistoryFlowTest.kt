package app.beverageinventory.history

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
import app.beverageinventory.data.network.NetworkModule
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
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The history in the real MainActivity and Hilt graph, offline (#66). */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
@RunWith(AndroidJUnit4::class)
class HistoryFlowTest {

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

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(session)

    @BindValue
    val database: AppDatabase = room.database

    private val supplier = aSupplier(name = "Aurora", deletedAt = SessionFakes.NOW)
    /** Deleted since the count, so its name shows in the history only. */
    private val juice = aProduct(supplier.id, name = "Suco de uva", deletedAt = SessionFakes.NOW)

    @Before
    fun storeACountThatWaitsToBeSent() = runTest {
        database.supplierDao().upsert(supplier)
        database.productDao().upsert(juice)
        val count = aCount(authorId = UUID.fromString(session.userId))
        CountRepository(database, OutboxWriter(database, clock), NetworkModule.json())
            .saveCount(count, listOf(anItem(count.id, juice.id, quantity = 9, note = "2 trincadas")))
    }

    @Test
    fun aTapOnACountShowsItsQuantitiesNotesAndStatusAndBackReturnsToTheHistory() {
        val tab = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText("Histórico")
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(tab).performClick()
        waitFor("1 produto · com observações")
        compose.onNodeWithText("14/03/2026 12:00").performClick()

        waitFor("Detalhes do relatório")
        waitFor("9 un")
        compose.onNodeWithText("Suco de uva").assertIsDisplayed()
        compose.onNodeWithText("2 trincadas").assertIsDisplayed()
        compose.onNodeWithText("Aguardando envio").assertIsDisplayed()

        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("1 produto · com observações")
        compose.onNode(tab).assertIsSelected()
    }

    /** The whole way of a correction by its author, offline: the last count of the product follows it (#135). */
    @Test
    fun theAuthorCorrectsAProductAndAddsOneThatWasLeftOut() {
        storeAReportOfWater()
        openTab("Histórico")
        waitFor("14/03/2026 13:00")
        compose.onNodeWithText("14/03/2026 13:00").performClick()
        waitFor("Água com gás")
        compose.onNodeWithText("Água com gás").performClick()
        waitFor("Unidades atuais: 4")
        compose.onNode(hasSetTextAction()).performTextInput("5")
        compose.onNodeWithText("Salvar").performClick()

        waitFor("De 4 para 5 un")
        compose.onNodeWithText("5 un").assertIsDisplayed()

        compose.onNodeWithText("Adicionar produto").performClick()
        waitFor("Buscar produto")
        compose.onNode(hasSetTextAction()).performTextInput("cafe")
        waitFor("Café em grãos")
        compose.onNodeWithText("Café em grãos").performClick()
        waitFor("Ainda não está neste relatório.")
        compose.onNode(hasSetTextAction()).performTextInput("2")
        compose.onNodeWithText("Salvar").performClick()

        // Back on the report, and not on the list of the products.
        waitFor("Adicionado com 2 un")
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("Editado")
        openTab("Contar")
        waitFor("Última contagem: 5 un em 14/03/2026 13:00")
        compose.onNodeWithText("Última contagem: 2 un em 14/03/2026 13:00").assertIsDisplayed()
    }

    private fun storeAReportOfWater() = runTest {
        val aurora = aSupplier(name = "Boreal")
        val water = aProduct(aurora.id, name = "Água com gás")
        database.supplierDao().upsert(aurora)
        listOf(water, aProduct(aurora.id, name = "Café em grãos")).forEach { database.productDao().upsert(it) }
        val count = aCount(countedAt = SessionFakes.NOW.plusSeconds(3600), authorId = UUID.fromString(session.userId))
        CountRepository(database, OutboxWriter(database, clock), NetworkModule.json())
            .saveCount(count, listOf(anItem(count.id, water.id, quantity = 4)))
    }

    private fun openTab(name: String) {
        val tab = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText(name)
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodes(tab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(tab).performClick()
    }

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }
}
