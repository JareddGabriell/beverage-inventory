package app.beverageinventory

import android.content.Context
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotEqualTo
import assertk.assertions.isTrue
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.w3c.dom.Element

/**
 * Cleartext HTTP only in debug builds (security.md). The unit tests run on the
 * debug variant only, so the debug case reads the merged resources, and the
 * release case reads the main sources, which src/debug overrides.
 */
@RunWith(AndroidJUnit4::class)
class NetworkSecurityConfigTest {

    @Test
    fun debugBuildAllowsCleartextHttp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // Looked up by name so that a missing file fails this assertion.
        @Suppress("DiscouragedApi")
        val id = context.resources.getIdentifier(CONFIG, "xml", context.packageName)
        assertThat(id).isNotEqualTo(0)

        assertThat(baseConfigCleartext(context.resources.getXml(id))).isEqualTo("true")
    }

    @Test
    fun mainSourcesForbidCleartextHttp() {
        val file = File("src/main/res/xml/$CONFIG.xml")
        assertThat(file.isFile).isTrue()
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)

        val baseConfig = document.getElementsByTagName("base-config").item(0) as Element?
        assertThat(baseConfig?.getAttribute("cleartextTrafficPermitted")).isEqualTo("false")
        // No domain-config may allow it either.
        val all = document.getElementsByTagName("*")
        val allowing = (0 until all.length).map { all.item(it) as Element }
            .filter { it.getAttribute("cleartextTrafficPermitted") == "true" }
            .map { it.tagName }
        assertThat(allowing).isEmpty()
    }

    @Test
    fun releaseDoesNotOverrideTheMainConfig() {
        assertThat(File("src/release/res/xml/$CONFIG.xml").exists()).isFalse()
    }

    @Test
    fun manifestUsesTheConfig() {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val application = factory.newDocumentBuilder().parse(File("src/main/AndroidManifest.xml"))
            .getElementsByTagName("application").item(0) as Element
        assertThat(application.getAttributeNS(ANDROID_NS, "networkSecurityConfig"))
            .isEqualTo("@xml/$CONFIG")
    }

    private fun baseConfigCleartext(parser: XmlResourceParser): String? {
        while (parser.next() != XmlResourceParser.END_DOCUMENT) {
            if (parser.eventType == XmlResourceParser.START_TAG && parser.name == "base-config") {
                return parser.getAttributeValue(null, "cleartextTrafficPermitted")
            }
        }
        return null
    }

    private companion object {
        const val CONFIG = "network_security_config"
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
