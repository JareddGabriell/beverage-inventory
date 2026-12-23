package app.beverageinventory

import app.beverageinventory.data.session.SessionModule
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isNotNull
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Test
import org.w3c.dom.Element

/**
 * The encrypted session never goes into a backup or a device transfer: the
 * Keystore key stays on the device, so a restored copy could not be
 * decrypted, and tokens must not reach a cloud backup (security.md).
 */
class BackupRulesTest {

    private val sessionFile = "datastore/${SessionModule.FILE_NAME}"

    @Test
    fun theFullBackupRulesOfApi30AndOlderExcludeTheSession() {
        val root = parse("backup_rules").documentElement

        assertThat(excludedFiles(root)).containsExactly(sessionFile)
    }

    @Test
    fun cloudBackupExcludesTheSession() {
        assertThat(excludedFiles(section("cloud-backup"))).containsExactly(sessionFile)
    }

    @Test
    fun deviceTransferExcludesTheSession() {
        assertThat(excludedFiles(section("device-transfer"))).containsExactly(sessionFile)
    }

    private fun section(name: String): Element {
        val section = parse("data_extraction_rules").getElementsByTagName(name).item(0) as Element?
        assertThat(section, name).isNotNull()
        return section!!
    }

    private fun excludedFiles(parent: Element): List<String> {
        val excludes = parent.getElementsByTagName("exclude")
        return (0 until excludes.length).map { excludes.item(it) as Element }
            .filter { it.getAttribute("domain") == "file" }
            .map { it.getAttribute("path") }
    }

    private fun parse(name: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$name.xml"))
}
