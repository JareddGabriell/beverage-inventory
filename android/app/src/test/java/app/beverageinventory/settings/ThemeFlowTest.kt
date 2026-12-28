package app.beverageinventory.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.core.DataStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.session.AuthApi
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.InMemoryStore
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionModule
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.data.settings.ThemeRepository
import app.beverageinventory.di.ClockModule
import assertk.assertThat
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.BindValue
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import dagger.hilt.android.testing.UninstallModules
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The theme setting from Conta, in the real MainActivity and Hilt graph (#69). */
@HiltAndroidTest
@UninstallModules(SessionModule::class, DatabaseModule::class, ClockModule::class)
@Config(application = HiltTestApplication::class, qualifiers = "w411dp-h891dp")
@RunWith(AndroidJUnit4::class)
class ThemeFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /** The clock of the session, which would have expired on the real one. */
    @BindValue
    val clock: Clock = SessionFakes.clock

    @BindValue
    val database: AppDatabase = inMemoryDatabase()

    @BindValue
    val api: AuthApi = FakeAuthApi()

    @BindValue
    val store: DataStore<Session?> = InMemoryStore(SessionFakes.session(role = "staff"))

    @Inject
    lateinit var themes: ThemeRepository

    @Before
    fun inject() = hilt.inject()

    @After
    fun closeDatabase() = database.close()

    @Test
    fun staffChoosesTheThemeInTheAccount() {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithContentDescription("Painel da conta").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Conta").performClick()
        compose.onNodeWithText("Tema").performClick()
        waitFor(option("Sistema") and isSelected())

        compose.onNode(option("Escuro")).performClick()

        waitFor(option("Escuro") and isSelected())
        runTest { assertThat(themes.mode.first()).isEqualTo(ThemeMode.Dark) }

        // What Android does from API 31 on when the mode of the app changes.
        compose.activityRule.scenario.recreate()
        waitFor(option("Escuro") and isSelected())
    }

    private fun option(label: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton) and hasText(label)

    /** DataStore answers on its own thread, so the screen changes a moment after the tap. */
    private fun waitFor(matcher: SemanticsMatcher) = compose.waitUntil(timeoutMillis = 5_000) {
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
    }
}
