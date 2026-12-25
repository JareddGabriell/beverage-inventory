package app.beverageinventory.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isTrue
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration layer: MigrationTestHelper on Robolectric. It creates the database
 * from an exported schema (app/schemas), and the app then opens it. Every
 * schema version bump needs a test here that creates the old version, inserts
 * rows, runs the migration with runMigrationsAndValidate and checks the rows.
 */
@RunWith(AndroidJUnit4::class)
class AppDatabaseSchemaTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
    )

    // LANDMINE: pass the absolute path, not the short name, to the helper. This
    // works around a bug in androidx.sqlite: SupportSQLiteDriver.open compares
    // the configured name with the requested path through
    // substringAfterLast('/'), which never matches a Windows path, so the short
    // name fails on Windows with IllegalArgumentException (it passes on Linux).
    // Present in sqlite-framework 2.6.2 (Room 2.8.5) up to 2.8.0-alpha04. Go
    // back to the short name once it is fixed there; check it on Windows (#77).
    private val databasePath: String
        get() = context.getDatabasePath(DatabaseModule.DATABASE_NAME).absolutePath

    /**
     * The phones that have version 1 carry this hash. If this fails, an entity
     * changed without a version bump: bump the version and add a Migration.
     * Once version 1 is in main, never change the expected value.
     */
    @Test
    fun theExportedVersion1IsFrozen() {
        helper.createDatabase(databasePath, 1).use { db ->
            db.query("SELECT identity_hash FROM room_master_table").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("e55d30a1eb539e2f77667f33525dbfcb")
            }
        }
    }

    /** Version 2 (#62), frozen as version 1 is once it is in main. */
    @Test
    fun theExportedVersion2IsFrozen() {
        helper.createDatabase(databasePath, 2).use { db ->
            db.query("SELECT identity_hash FROM room_master_table").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("a43d1652bce9a0c40730660cf6751e89")
            }
        }
    }

    @Test
    fun theAppOpensADatabaseCreatedFromTheExportedVersion1() = runTest {
        helper.createDatabase(databasePath, 1).use { db ->
            db.execSQL(
                "INSERT INTO supplier (id, name, whatsapp, notes, updated_at, deleted_at) " +
                    "VALUES (X'6f1c2a4e1d0b4b7e9a352f8e7c1d9b01', 'Aurora', NULL, NULL, 1773489600000, NULL)",
            )
            db.execSQL(
                "INSERT INTO outbox " +
                    "(entity_type, entity_id, payload, author_id, created_at, status, rejection_reason) " +
                    "VALUES ('SUPPLIER', X'6f1c2a4e1d0b4b7e9a352f8e7c1d9b01', '{}', " +
                    "X'a1b2c3d4e5f64a7b8c9d0e1f2a3b4c05', 1773489600000, 'PENDING', NULL)",
            )
        }
        val supplierId = UUID.fromString("6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01")
        val editedAt = Instant.ofEpochMilli(1773489600000)

        val database = DatabaseModule.database(context)
        try {
            assertThat(database.supplierDao().observeAll().first()).containsExactly(
                SupplierEntity(supplierId, "Aurora", null, null, updatedAt = editedAt, deletedAt = null),
            )
            assertThat(database.outboxDao().pending()).containsExactly(
                OutboxEntryEntity(
                    id = 1,
                    entityType = OutboxEntityType.SUPPLIER,
                    entityId = supplierId,
                    payload = "{}",
                    authorId = UUID.fromString("a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c05"),
                    createdAt = editedAt,
                ),
            )
        } finally {
            database.close()
        }
    }

    /**
     * Version 2 adds whether the pull is stuck (#62). The queue and the
     * cursor stay, and the pull is not stuck until a run finds it so.
     */
    @Test
    fun version1MigratesToVersion2KeepingTheQueueAndTheCursor() {
        helper.createDatabase(databasePath, 1).use { db ->
            db.execSQL(
                "INSERT INTO outbox " +
                    "(entity_type, entity_id, payload, author_id, created_at, status, rejection_reason) " +
                    "VALUES ('COUNT', X'6f1c2a4e1d0b4b7e9a352f8e7c1d9b01', '{}', " +
                    "X'a1b2c3d4e5f64a7b8c9d0e1f2a3b4c05', 1773489600000, 'REJECTED', 'NO_ITEMS')",
            )
            db.execSQL("INSERT INTO sync_cursor (cursor, id) VALUES ('c1', 1)")
        }

        helper.runMigrationsAndValidate(databasePath, 2, true).use { db ->
            assertThat(db.firstString("SELECT rejection_reason FROM outbox WHERE status = 'REJECTED'"))
                .isEqualTo("NO_ITEMS")
            assertThat(db.firstString("SELECT cursor FROM sync_cursor")).isEqualTo("c1")
            assertThat(db.firstString("SELECT COUNT(*) FROM sync_pull_stuck")).isEqualTo("0")
        }
    }

    private fun SupportSQLiteDatabase.firstString(sql: String): String? = query(sql).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}
