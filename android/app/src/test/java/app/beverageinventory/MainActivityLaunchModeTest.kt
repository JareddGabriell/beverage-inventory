package app.beverageinventory

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test
import org.junit.runner.RunWith

/**
 * One screen at a time (#134). Opened from the package installer and then from
 * the launcher, Android would put a second activity over the first, and the
 * first would later finalize a draft that the second changed.
 */
@RunWith(AndroidJUnit4::class)
class MainActivityLaunchModeTest {

    @Test
    fun theLauncherReturnsToTheScreenThatIsOpen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val activity = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)

        assertThat(activity.launchMode).isEqualTo(ActivityInfo.LAUNCH_SINGLE_TOP)
    }
}
