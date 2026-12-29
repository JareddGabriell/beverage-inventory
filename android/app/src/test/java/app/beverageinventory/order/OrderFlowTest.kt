package app.beverageinventory.order

import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.core.content.getSystemService
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.aCount
import app.beverageinventory.data.local.aProduct
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.local.anItem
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
import app.beverageinventory.testing.MovableClock
import assertk.assertThat
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import java.time.Duration
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The suggested order in the real MainActivity and Hilt graph, offline (#67). */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class, SettingsDataStoreModule::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
@RunWith(AndroidJUnit4::class)
class OrderFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @BindValue
    val settings: DataStore<Preferences> = InMemorySettings()

    private val time = MovableClock(SessionFakes.NOW)

    @BindValue
    val clock: Clock = time

    @BindValue
    val api: AuthApi = FakeAuthApi()

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(SessionFakes.session(role = "manager"))

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    private val supplier = aSupplier(name = "Aurora").copy(whatsapp = "5511900000000")
    private val juice = aProduct(supplier.id, name = "Suco de uva")

    /** 24 - 7 = 17 units: 3 packages of 6. */
    @Before
    fun storeALowCountOfAnotherPhone() = runTest {
        database.supplierDao().upsert(supplier)
        database.productDao().upsert(juice)
        val count = aCount()
        database.countDao().insertIfAbsent(count, listOf(anItem(count.id, juice.id, quantity = 7)))
    }

    @After
    fun closeDatabase() = database.close()

    @Test
    fun theManagerAdjustsTheOrderAndSendsItOnWhatsApp() {
        openTheOrder()
        waitFor("3 conjuntos de 6")
        compose.onNodeWithContentDescription("Mais um conjunto de Suco de uva").performClick()
        waitFor("4 conjuntos de 6")

        tap("Enviar no WhatsApp")

        val intent = shadowOf(compose.activity).nextStartedActivity
        assertThat(intent.action).isEqualTo(Intent.ACTION_VIEW)
        assertThat(intent.data?.host to intent.data?.path).isEqualTo("wa.me" to "/5511900000000")
        assertThat(intent.data?.getQueryParameter("text"))
            .isEqualTo("Olá! Segue o pedido de bebidas do restaurante (14/03/2026):\n• Suco de uva: 24 un\nObrigado!")

        // The adjustment ends with the screen.
        compose.onNodeWithContentDescription("Voltar").performClick()
        waitFor("1 produto")
        compose.onNode(ordersTab).assertIsSelected()
        compose.onNodeWithText("Aurora").performClick()
        waitFor("3 conjuntos de 6")
    }

    @Test
    fun theEditedMessageIsCopied() {
        openTheOrder()
        waitFor("3 conjuntos de 6")
        compose.onNode(hasSetTextAction()).performTextReplacement("Bom dia! 18 sucos.")

        tap("Copiar mensagem")

        val clip = compose.activity.getSystemService<ClipboardManager>()?.primaryClip
        assertThat(clip?.getItemAt(0)?.text?.toString()).isEqualTo("Bom dia! 18 sucos.")
    }

    @Test
    fun aPhoneWithoutAnAppForTheLinkSaysSo() {
        shadowOf(compose.activity.application).checkActivities(true)
        openTheOrder()
        waitFor("3 conjuntos de 6")

        tap("Enviar no WhatsApp")

        waitFor("Não foi possível abrir o WhatsApp")
    }

    /** The phone can stay on the order overnight: what the manager reads is what goes. */
    @Test
    fun theMessageHasTheDateOfTheDayTheManagerComesBack() {
        openTheOrder()
        waitFor("3 conjuntos de 6")
        waitFor("(14/03/2026)")
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        time.advance(Duration.ofDays(1))

        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        waitFor("(15/03/2026)")
    }

    private fun openTheOrder() {
        compose.waitUntil(timeoutMillis = 5_000) { compose.onAllNodes(ordersTab).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(ordersTab).performClick()
        waitFor("1 produto")
        compose.onNodeWithText("Aurora").performClick()
    }

    private fun tap(button: String) {
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(button))
        compose.onNodeWithText(button).performClick()
        compose.waitForIdle()
    }

    /** Room answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(text: String) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    }

    private companion object {
        val ordersTab = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText("Pedidos")
    }
}
