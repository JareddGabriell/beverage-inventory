package app.beverageinventory

import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * What enableEdgeToEdge() (androidx.activity) sets on the MainActivity window
 * with its default styles, beyond what the platform already does.
 *
 * Each assertion fails when MainActivity does not call enableEdgeToEdge().
 * Window state that the platform sets by itself on these SDKs is not
 * asserted, because it would pass without the call: transparent bars and the
 * enforced navigation bar contrast from API 35 with targetSdk 35 or later,
 * and light system bar icons in dark mode.
 *
 * Two SDKs, because androidx.activity has one code path for API 30 to 34 and
 * another for API 35 and later. API 34 is also where the cutout mode has a
 * visible effect: from API 35, with targetSdk 35 or later, the platform
 * treats LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT as ALWAYS.
 *
 * The screenshot tests host their content in the test ComponentActivity, not
 * in MainActivity, so they never call enableEdgeToEdge(). This test is what
 * shows a change of these defaults when androidx.activity is updated
 * (issue #28).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34, 37])
class MainActivityEdgeToEdgeTest {

    @Test
    fun setsTheCutoutModeToAlways() {
        onMainActivityWindow { window ->
            assertThat(window.attributes.layoutInDisplayCutoutMode)
                .isEqualTo(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS)
        }
    }

    @Test
    fun setsDarkSystemBarIconsInLightMode() {
        onMainActivityWindow { window ->
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            assertThat(controller.isAppearanceLightStatusBars).isTrue()
            assertThat(controller.isAppearanceLightNavigationBars).isTrue()
        }
    }

    /** The tab bar draws behind the navigation bar, so the system must not put its own scrim over it (#61). */
    @Test
    fun leavesTheNavigationBarWithoutAScrim() {
        onMainActivityWindow { window ->
            assertThat(window.isNavigationBarContrastEnforced).isFalse()
        }
    }

    private fun onMainActivityWindow(check: (Window) -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> check(activity.window) }
        }
    }
}
