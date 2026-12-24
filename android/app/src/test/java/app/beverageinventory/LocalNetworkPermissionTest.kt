package app.beverageinventory

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.isFalse
import java.io.File
import org.junit.Test
import org.junit.runner.RunWith

/**
 * From Android 17 (targetSdk 37), an app needs ACCESS_LOCAL_NETWORK to reach a
 * private address; without it the connection is dropped and the login times
 * out as no connection. The debug build talks to the development machine
 * (10.0.2.2 from the emulator, a LAN IP from a phone), so it asks for it. The
 * release build calls a public HTTPS server and does not.
 */
@RunWith(AndroidJUnit4::class)
class LocalNetworkPermissionTest {

    @Test
    fun theDebugBuildRequestsLocalNetworkAccess() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)

        assertThat(info.requestedPermissions.orEmpty().toList()).contains(PERMISSION)
    }

    @Test
    fun theMainManifestDoesNotRequestIt() {
        assertThat(PERMISSION in File("src/main/AndroidManifest.xml").readText()).isFalse()
    }

    private companion object {
        const val PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"
    }
}
