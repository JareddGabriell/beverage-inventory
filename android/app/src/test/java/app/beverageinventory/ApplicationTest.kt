package app.beverageinventory

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isInstanceOf
import dagger.hilt.internal.GeneratedComponentManagerHolder
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The application class of the manifest is the Hilt one. Robolectric creates
 * the application the manifest declares, so this fails while the manifest
 * names none (or a class without @HiltAndroidApp).
 */
@RunWith(AndroidJUnit4::class)
class ApplicationTest {

    @Test
    fun manifestApplicationHostsTheHiltComponent() {
        val application = ApplicationProvider.getApplicationContext<Application>()

        assertThat(application).isInstanceOf(BeverageInventoryApplication::class)
        assertThat(application).isInstanceOf(GeneratedComponentManagerHolder::class)
    }
}
