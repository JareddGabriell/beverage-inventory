package app.beverageinventory.probe

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration layer: MigrationTestHelper on Robolectric. It creates the database
 * from the exported schema of the old version (app/schemas), runs the
 * migration, and validates the result against the exported schema of the new
 * version. Every schema version bump needs a test like this one.
 */
@RunWith(AndroidJUnit4::class)
class ProbeMigrationTest {

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        ProbeDatabase::class.java,
    )

    // LANDMINE: pass the absolute path, not the short name, to the helper. This
    // works around a bug in androidx.sqlite: SupportSQLiteDriver.open compares
    // the configured name with the requested path through
    // substringAfterLast('/'), which never matches a Windows path, so the short
    // name fails on Windows with IllegalArgumentException (it passes on Linux).
    // Present in sqlite-framework 2.6.2 (Room 2.8.5) up to 2.8.0-alpha04. Go
    // back to the short name once it is fixed there; check it on Windows (#77).
    private val databasePath: String
        get() = InstrumentationRegistry.getInstrumentation().targetContext
            .getDatabasePath(DATABASE).absolutePath

    @Test
    fun migration1To2KeepsExistingRows() {
        helper.createDatabase(databasePath, 1).use { db ->
            db.execSQL(
                "INSERT INTO probe (id, name) VALUES ('6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01', 'Agua')",
            )
        }

        val migrated = helper.runMigrationsAndValidate(databasePath, 2, true, MIGRATION_1_2)

        migrated.query("SELECT name, deleted_at FROM probe").use { cursor ->
            assertThat(cursor.moveToFirst()).isTrue()
            assertThat(cursor.getString(0)).isEqualTo("Agua")
            assertThat(cursor.isNull(1)).isTrue()
            assertThat(cursor.count).isEqualTo(1)
        }
    }

    private companion object {
        const val DATABASE = "probe-migration-test"
    }
}
