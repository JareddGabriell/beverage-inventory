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

    @Test
    fun migration1To2KeepsExistingRows() {
        helper.createDatabase(DATABASE, 1).use { db ->
            db.execSQL(
                "INSERT INTO probe (id, name) VALUES ('6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01', 'Agua')",
            )
        }

        val migrated = helper.runMigrationsAndValidate(DATABASE, 2, true, MIGRATION_1_2)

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
