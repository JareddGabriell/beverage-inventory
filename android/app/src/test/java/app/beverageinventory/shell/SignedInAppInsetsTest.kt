package app.beverageinventory.shell

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.navigation.CountKey
import app.beverageinventory.navigation.HistoryKey
import app.beverageinventory.navigation.OrdersKey
import app.beverageinventory.navigation.SuppliersKey
import app.beverageinventory.placeholder.ComingSoon
import app.beverageinventory.ui.theme.BeverageInventoryTheme
import assertk.assertThat
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isLessThanOrEqualTo
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The bars of the app stay clear of the system bars. Robolectric has none, so
 * the test dispatches their insets to the window of an edge-to-edge activity,
 * as MainActivity is.
 */
@RunWith(AndroidJUnit4::class)
class SignedInAppInsetsTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun showWithSystemBars() {
        compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
        compose.setContent {
            BeverageInventoryTheme {
                SignedInApp(
                    username = SessionFakes.USERNAME,
                    isManager = true,
                    sync = SyncIndicatorUiState.Synced,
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
        compose.runOnUiThread {
            val decor = compose.activity.window.decorView
            fun pixels(size: Dp) = (size.value * decor.resources.displayMetrics.density).toInt()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, pixels(STATUS_BAR), 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, pixels(NAVIGATION_BAR)))
                .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(pixels(CUTOUT), 0, 0, 0))
                .build()
            ViewCompat.dispatchApplyWindowInsets(decor, insets)
        }
    }

    @Test
    fun theTopBarOfTheTabsIsBelowTheStatusBar() {
        val avatar = compose.onNodeWithContentDescription("Painel da conta").getBoundsInRoot()

        assertThat(avatar.top.value).isGreaterThanOrEqualTo(STATUS_BAR.value - TOLERANCE)
    }

    @Test
    fun theTabsAreAboveTheNavigationBar() {
        val screen = compose.onRoot().getBoundsInRoot()
        val label = compose.onNodeWithText("Contar", useUnmergedTree = true).getBoundsInRoot()

        assertThat(label.bottom.value).isLessThanOrEqualTo((screen.bottom - NAVIGATION_BAR).value + TOLERANCE)
    }

    @Test
    fun anOpenedScreenIsBelowTheStatusBar() {
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Conta").performClick()

        val back = compose.onNodeWithContentDescription("Voltar").getBoundsInRoot()
        assertThat(back.top.value).isGreaterThanOrEqualTo(STATUS_BAR.value - TOLERANCE)
    }

    /** In landscape, on the side of the camera. */
    @Test
    fun theContentIsClearOfTheDisplayCutout() {
        compose.onNodeWithContentDescription("Painel da conta").performClick()
        compose.onNodeWithText("Conta").performClick()

        val entry = compose.onNodeWithText("Tema", useUnmergedTree = true).getBoundsInRoot()
        assertThat(entry.left.value).isGreaterThanOrEqualTo(CUTOUT.value + LIST_ICON.value - TOLERANCE)
    }

    private companion object {
        /** Taller than on most phones, so a bar without its insets cannot pass by its own padding. */
        val STATUS_BAR = 80.dp
        val NAVIGATION_BAR = 80.dp
        val CUTOUT = 80.dp

        /** The start padding of a list item, and its icon. */
        val LIST_ICON = 40.dp
        const val TOLERANCE = 1f
    }
}
