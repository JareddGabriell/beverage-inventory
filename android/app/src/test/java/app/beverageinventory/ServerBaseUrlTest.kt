package app.beverageinventory

import assertk.assertThat
import assertk.assertions.isEqualTo
import org.junit.Test

/**
 * The debug build talks to the server on the development machine, which the
 * emulator reaches at 10.0.2.2 (docs/dev-environment.md). The unit tests run
 * against the debug variant; the release URL is checked in app/build.gradle.kts.
 */
class ServerBaseUrlTest {

    @Test
    fun debugBuildPointsAtTheHostMachineSeenFromTheEmulator() {
        assertThat(BuildConfig.SERVER_BASE_URL).isEqualTo("http://10.0.2.2:8080/")
    }
}
