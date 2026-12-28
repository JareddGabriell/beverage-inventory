package app.beverageinventory.ui.theme

import android.content.ComponentName
import android.content.Context
import android.util.TypedValue
import android.view.ContextThemeWrapper
import androidx.compose.ui.graphics.toArgb
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.MainActivity
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The XML theme of the window, which Android draws before Compose has a first
 * frame and which gives the splash its background (#40). Its colors exist in
 * XML too, so this keeps them in step with Color.kt.
 */
@RunWith(AndroidJUnit4::class)
class WindowThemeTest {

    @Test
    @Config(qualifiers = "notnight")
    fun theLightWindowHasTheLightBackground() {
        assertThat(hex(attribute(android.R.attr.windowBackground).data))
            .isEqualTo(hex(LightColorScheme.background.toArgb()))
        assertThat(attribute(android.R.attr.isLightTheme).data != 0).isEqualTo(true)
    }

    @Test
    @Config(qualifiers = "night")
    fun theDarkWindowHasTheDarkBackground() {
        assertThat(hex(attribute(android.R.attr.windowBackground).data))
            .isEqualTo(hex(DarkColorScheme.background.toArgb()))
        assertThat(attribute(android.R.attr.isLightTheme).data != 0).isEqualTo(false)
    }

    /** From the theme the manifest gives to MainActivity. */
    private fun attribute(id: Int): TypedValue {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        return TypedValue().also { ContextThemeWrapper(context, activity.themeResource).theme.resolveAttribute(id, it, true) }
    }

    private fun hex(color: Int) = "#%08X".format(color)
}
