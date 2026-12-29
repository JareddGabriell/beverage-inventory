package app.beverageinventory.shell

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.navigation.CountKey
import app.beverageinventory.navigation.HistoryKey
import app.beverageinventory.navigation.OrdersKey
import app.beverageinventory.navigation.SuppliersKey
import app.beverageinventory.placeholder.ComingSoon
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tabs, the avatar panel and the account, per role, in light and dark (Roborazzi). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class SignedInAppScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun managerTabs() = capture(isManager = true, darkTheme = false)

    @Test
    fun managerTabsDark() = capture(isManager = true, darkTheme = true)

    @Test
    fun staffTabs() = capture(isManager = false, darkTheme = false)

    @Test
    fun staffTabsDark() = capture(isManager = false, darkTheme = true)

    /** A common width, where the longest label has no room at its full size. */
    @Test
    @Config(qualifiers = "w360dp-h800dp-320dpi")
    fun managerTabsNarrow() = capture(isManager = true, darkTheme = false)

    /** The narrowest phone in use, with the largest text most people choose. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-320dpi", fontScale = 1.3f)
    fun managerTabsNarrowWithLargeText() =
        capture(isManager = true, darkTheme = false, sync = SyncIndicatorUiState.Offline(queued = 128))

    @Test
    fun sending() = capture(isManager = false, darkTheme = false, sync = SyncIndicatorUiState.Sending(items = 3))

    @Test
    fun sendingDark() = capture(isManager = false, darkTheme = true, sync = SyncIndicatorUiState.Sending(items = 3))

    @Test
    fun offline() = capture(isManager = false, darkTheme = false, sync = SyncIndicatorUiState.Offline(queued = 2))

    @Test
    fun offlineDark() = capture(isManager = false, darkTheme = true, sync = SyncIndicatorUiState.Offline(queued = 2))

    @Test
    fun waitingForManager() =
        capture(isManager = false, darkTheme = false, sync = SyncIndicatorUiState.WaitingForManager(items = 2))

    @Test
    fun waitingForManagerDark() =
        capture(isManager = false, darkTheme = true, sync = SyncIndicatorUiState.WaitingForManager(items = 2))

    @Test
    fun notReceiving() = capture(isManager = false, darkTheme = false, sync = SyncIndicatorUiState.NotReceiving)

    @Test
    fun notReceivingDark() = capture(isManager = false, darkTheme = true, sync = SyncIndicatorUiState.NotReceiving)

    @Test
    fun accountPanel() = capturePanel(darkTheme = false)

    @Test
    fun accountPanelDark() = capturePanel(darkTheme = true)

    @Test
    fun managerAccount() = capture(isManager = true, darkTheme = false) { openAccount() }

    @Test
    fun managerAccountDark() = capture(isManager = true, darkTheme = true) { openAccount() }

    @Test
    fun staffAccount() = capture(isManager = false, darkTheme = false) { openAccount() }

    @Test
    fun staffAccountDark() = capture(isManager = false, darkTheme = true) { openAccount() }

    /** A session of a build from before #122 has no username until its next refresh. */
    @Test
    fun tabsWithoutAUsername() = capture(isManager = true, darkTheme = false, username = "")

    @Test
    fun tabsWithoutAUsernameDark() = capture(isManager = true, darkTheme = true, username = "")

    @Test
    fun accountWithoutAUsername() = capture(isManager = true, darkTheme = false, username = "") { openAccount() }

    @Test
    fun accountWithoutAUsernameDark() = capture(isManager = true, darkTheme = true, username = "") { openAccount() }

    private fun capture(
        isManager: Boolean,
        darkTheme: Boolean,
        sync: SyncIndicatorUiState = SyncIndicatorUiState.Synced,
        username: String = SessionFakes.USERNAME,
        open: () -> Unit = {},
    ) {
        show(isManager, darkTheme, sync, username)
        open()
        compose.onRoot().captureRoboImage()
    }

    /**
     * The items of the panel, on the color of the menu. Robolectric draws
     * nothing of the menu's own window, so an image of the open menu would
     * approve an empty screen.
     */
    private fun capturePanel(darkTheme: Boolean) {
        compose.setContent {
            BeverageInventoryTheme(darkTheme = darkTheme) {
                Surface(color = MenuDefaults.containerColor) {
                    Column(Modifier.width(IntrinsicSize.Max)) { AccountPanelItems(onAccount = {}, onSignOut = {}) }
                }
            }
        }
        compose.onRoot().captureRoboImage()
    }

    private fun show(
        isManager: Boolean,
        darkTheme: Boolean,
        sync: SyncIndicatorUiState,
        username: String,
    ) = compose.setContent {
        BeverageInventoryTheme(darkTheme = darkTheme) {
            SignedInApp(
                username,
                isManager,
                sync,
                onSignOut = {},
                dataEntries = {
                    entry<SuppliersKey> { ComingSoon() }
                    entry<CountKey> { ComingSoon() }
                    entry<OrdersKey> { ComingSoon() }
                    entry<HistoryKey> { ComingSoon() }
                },
            )
        }
    }

    private fun openPanel() = compose.onNodeWithContentDescription("Painel da conta").performClick()

    private fun openAccount() {
        openPanel()
        compose.onNodeWithText("Conta").performClick()
        compose.waitForIdle()
    }
}
