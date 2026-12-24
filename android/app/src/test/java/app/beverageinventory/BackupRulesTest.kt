package app.beverageinventory

import app.beverageinventory.data.local.DatabaseModule
import app.beverageinventory.data.session.SessionModule
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isNotNull
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Test
import org.w3c.dom.Element

/**
 * The encrypted session and the local database never go into a backup or a
 * device transfer. The Keystore key stays on the device, so a restored session
 * could not be decrypted, and tokens must not reach a cloud backup
 * (security.md). The database holds personal data: staff names, supplier
 * phone numbers and notes (decided in #45).
 */
class BackupRulesTest {

    private val sessionFile = "datastore/${SessionModule.FILE_NAME}"

    /** SQLite keeps rows in the files next to the database too, the newest ones in -wal. */
    private val databaseFiles = listOf("", "-journal", "-shm", "-wal")
        .map { DatabaseModule.DATABASE_NAME + it }
        .toTypedArray()

    @Test
    fun theFullBackupRulesOfApi30AndOlderExcludeTheSession() {
        val root = parse("backup_rules").documentElement

        assertThat(excludedFiles(root)).containsExactly(sessionFile)
    }

    @Test
    fun theFullBackupRulesOfApi30AndOlderExcludeTheDatabase() {
        val root = parse("backup_rules").documentElement

        assertThat(excludedDatabases(root)).containsExactlyInAnyOrder(*databaseFiles)
    }

    @Test
    fun cloudBackupExcludesTheSession() {
        assertThat(excludedFiles(section("cloud-backup"))).containsExactly(sessionFile)
    }

    @Test
    fun cloudBackupExcludesTheDatabase() {
        assertThat(excludedDatabases(section("cloud-backup"))).containsExactlyInAnyOrder(*databaseFiles)
    }

    @Test
    fun deviceTransferExcludesTheSession() {
        assertThat(excludedFiles(section("device-transfer"))).containsExactly(sessionFile)
    }

    @Test
    fun deviceTransferExcludesTheDatabase() {
        assertThat(excludedDatabases(section("device-transfer"))).containsExactlyInAnyOrder(*databaseFiles)
    }

    private fun section(name: String): Element {
        val section = parse("data_extraction_rules").getElementsByTagName(name).item(0) as Element?
        assertThat(section, name).isNotNull()
        return section!!
    }

    private fun excludedFiles(parent: Element) = excluded(parent, domain = "file")

    private fun excludedDatabases(parent: Element) = excluded(parent, domain = "database")

    private fun excluded(parent: Element, domain: String): List<String> {
        val excludes = parent.getElementsByTagName("exclude")
        return (0 until excludes.length).map { excludes.item(it) as Element }
            .filter { it.getAttribute("domain") == domain }
            .map { it.getAttribute("path") }
    }

    private fun parse(name: String) =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/xml/$name.xml"))
}
