package app.beverageinventory

import android.graphics.drawable.ColorDrawable
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onRoot
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.settings.ThemeMode
import app.beverageinventory.data.settings.ThemeRepository
import app.beverageinventory.ui.theme.DarkColorScheme
import app.beverageinventory.ui.theme.LightColorScheme
import assertk.assertThat
import assertk.assertions.isEqualTo
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The real MainActivity follows the theme mode, whatever the mode of the
 * system: the screen, the window behind it and the system bar icons (#69).
 *
 * Two SDKs: before API 31 the activity is all that applies the mode, because
 * Android has none for the app.
 */
@HiltAndroidTest
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = HiltTestApplication::class, sdk = [30, 37])
@RunWith(AndroidJUnit4::class)
class MainActivityThemeTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var themes: ThemeRepository

    @Before
    fun inject() = hilt.inject()

    @Test
    @Config(qualifiers = "notnight")
    fun darkWinsOverALightSystem() = opened(ThemeMode.Dark) { it.shows(DarkColorScheme, darkBarIcons = false) }

    @Test
    @Config(qualifiers = "night")
    fun lightWinsOverADarkSystem() = opened(ThemeMode.Light) { it.shows(LightColorScheme, darkBarIcons = true) }

    @Test
    @Config(qualifiers = "notnight")
    fun systemIsLightOnALightSystem() = opened(ThemeMode.System) { it.shows(LightColorScheme, darkBarIcons = true) }

    @Test
    @Config(qualifiers = "night")
    fun systemIsDarkOnADarkSystem() = opened(ThemeMode.System) { it.shows(DarkColorScheme, darkBarIcons = false) }

    @Test
    @Config(qualifiers = "notnight")
    fun aChangeAppliesToTheOpenApp() = opened(ThemeMode.Light) {
        it.shows(LightColorScheme, darkBarIcons = true)

        runTest { themes.setMode(ThemeMode.Dark) }

        it.shows(DarkColorScheme, darkBarIcons = false)
    }

    /** From API 31 on, Android recreates the activity when the mode of the app changes. */
    @Test
    @Config(qualifiers = "notnight")
    fun theModeStaysWhenTheActivityIsRecreated() = opened(ThemeMode.Dark) {
        it.shows(DarkColorScheme, darkBarIcons = false)

        it.recreate()

        it.shows(DarkColorScheme, darkBarIcons = false)
    }

    private fun opened(mode: ThemeMode, check: (ActivityScenario<MainActivity>) -> Unit) {
        runTest { themes.setMode(mode) }
        ActivityScenario.launch(MainActivity::class.java).use(check)
    }

    /** DataStore answers on its own thread, so the mode arrives a moment after the first frame. */
    private fun ActivityScenario<MainActivity>.shows(scheme: ColorScheme, darkBarIcons: Boolean) {
        val expected = Look(hex(scheme.background.toArgb()), hex(scheme.background.toArgb()), darkBarIcons, darkBarIcons)
        runCatching { compose.waitUntil(timeoutMillis = 5_000) { look() == expected } }
        assertThat(look()).isEqualTo(expected)
    }

    private data class Look(
        val screen: String,
        val window: String,
        val darkStatusBarIcons: Boolean,
        val darkNavigationBarIcons: Boolean,
    )

    private fun ActivityScenario<MainActivity>.look(): Look {
        val screen = hex(compose.onRoot().captureToImage().toPixelMap()[0, 0].toArgb())
        lateinit var look: Look
        onActivity { activity ->
            val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            look = Look(
                screen = screen,
                window = (activity.window.decorView.background as? ColorDrawable)?.let { hex(it.color) } ?: "not a color",
                darkStatusBarIcons = bars.isAppearanceLightStatusBars,
                darkNavigationBarIcons = bars.isAppearanceLightNavigationBars,
            )
        }
        return look
    }

    private fun hex(color: Int) = "#%08X".format(color)
}
