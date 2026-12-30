package app.beverageinventory.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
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

    /** Version 3 (#118), frozen as version 1 is once it is in main. */
    @Test
    fun theExportedVersion3IsFrozen() {
        helper.createDatabase(databasePath, 3).use { db ->
            db.query("SELECT identity_hash FROM room_master_table").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("4798b889b8d6ef4b4d9704839bf01ba4")
            }
        }
    }

    /** Version 4 (#133), frozen as version 1 is once it is in main. */
    @Test
    fun theExportedVersion4IsFrozen() {
        helper.createDatabase(databasePath, 4).use { db ->
            db.query("SELECT identity_hash FROM room_master_table").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("e20ec190dc440214e9865979631bd8c1")
            }
        }
    }

    /**
     * Opened by the app itself, with the foreign keys as Room sets them. The
     * count keeps its item although version 3 builds stock_count again.
     */
    @Test
    fun theAppOpensADatabaseCreatedFromTheExportedVersion1() = runTest {
        helper.createDatabase(databasePath, 1).use { db ->
            db.execSQL(
                "INSERT INTO stock_count (id, supplier_id, author_id, counted_at) " +
                    "VALUES (X'0b6f6c1e4a524a8e9a0c6d1f1f7c2a03', X'6f1c2a4e1d0b4b7e9a352f8e7c1d9b01', " +
                    "X'a1b2c3d4e5f64a7b8c9d0e1f2a3b4c05', 1773489600000)",
            )
            db.execSQL(
                "INSERT INTO stock_count_item (id, stock_count_id, product_id, quantity, note) " +
                    "VALUES (X'0b6f6c1e4a524a8e9a0c6d1f1f7c2a04', X'0b6f6c1e4a524a8e9a0c6d1f1f7c2a03', " +
                    "X'0b6f6c1e4a524a8e9a0c6d1f1f7c2a05', 7, NULL)",
            )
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
            val stored = database.countDao().observeAll().first().single()
            assertThat(stored.count.id).isEqualTo(UUID.fromString("0b6f6c1e-4a52-4a8e-9a0c-6d1f1f7c2a03"))
            assertThat(stored.items.map { it.quantity }).containsExactly(7)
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

    /**
     * Version 3 (#118): products get a package type from their units, as in
     * the server's V7, counts lose their supplier and users have a username.
     * The queue stays as it was written, and the cursor goes: only a pull from
     * the start brings the usernames, which did not change on the server.
     */
    @Test
    fun version2MigratesToVersion3KeepingTheCountsTheCatalogAndTheQueue() {
        helper.createDatabase(databasePath, 2).use { db ->
            db.execSQL(
                "INSERT INTO product (id, supplier_id, name, description, units_per_package, min_stock, target_stock, " +
                    "updated_at, deleted_at) VALUES " +
                    "(X'a1', X'51', 'Refrigerante', 'Lata', 12, 10, 24, 1773489600000, NULL), " +
                    "(X'a2', X'51', 'Vinho', NULL, 1, NULL, NULL, 1773489600000, 1773489600001)",
            )
            db.execSQL("INSERT INTO stock_count (id, supplier_id, author_id, counted_at) VALUES (X'c1', X'51', X'b1', 1773489600000)")
            db.execSQL(
                "INSERT INTO stock_count_item (id, stock_count_id, product_id, quantity, note) " +
                    "VALUES (X'e1', X'c1', X'a1', 7, '2 trincadas')",
            )
            db.execSQL("INSERT INTO app_user (id, name, active) VALUES (X'b1', 'Ana Teste', 0)")
            db.execSQL(
                "INSERT INTO outbox " +
                    "(entity_type, entity_id, payload, author_id, created_at, status, rejection_reason) " +
                    "VALUES ('COUNT', X'c1', '{\"supplierId\":\"x\"}', X'b1', 1773489600000, 'PENDING', NULL)",
            )
            db.execSQL("INSERT INTO sync_cursor (cursor, id) VALUES ('c1', 1)")
        }

        helper.runMigrationsAndValidate(databasePath, 3, true, *DatabaseModule.migrations).use { db ->
            assertThat(
                db.rows(
                    "SELECT hex(id), hex(supplier_id), name, description, package_type, units_per_package, min_stock, " +
                        "target_stock, updated_at, deleted_at FROM product ORDER BY id",
                ),
            ).containsExactly(
                "A1|51|Refrigerante|Lata|BOX|12|10|24|1773489600000|null",
                "A2|51|Vinho|null|UNIT|1|null|null|1773489600000|1773489600001",
            )
            assertThat(db.rows("SELECT hex(id), hex(author_id), counted_at FROM stock_count"))
                .containsExactly("C1|B1|1773489600000")
            assertThat(db.rows("SELECT hex(id), hex(stock_count_id), hex(product_id), quantity, note FROM stock_count_item"))
                .containsExactly("E1|C1|A1|7|2 trincadas")
            // The name stands in until the pull from the start replaces it.
            assertThat(db.rows("SELECT hex(id), username, active FROM app_user")).containsExactly("B1|Ana Teste|0")
            assertThat(db.rows("SELECT id, status, payload FROM outbox")).containsExactly("1|PENDING|{\"supplierId\":\"x\"}")
            assertThat(db.rows("SELECT cursor FROM sync_cursor")).isEmpty()
        }
    }

    /**
     * Version 4 (#133): the reports with their edits and orders. Nothing of
     * what is there changes, and the cursor goes: a build before this one
     * moved it past the types it did not know.
     */
    @Test
    fun version3MigratesToVersion4KeepingTheCountsTheCatalogAndTheQueue() {
        helper.createDatabase(databasePath, 3).use { db ->
            db.execSQL(
                "INSERT INTO product (id, supplier_id, name, description, package_type, units_per_package, min_stock, " +
                    "target_stock, updated_at, deleted_at) VALUES " +
                    "(X'a1', X'51', 'Refrigerante', 'Lata', 'BOX', 12, 10, 24, 1773489600000, NULL)",
            )
            db.execSQL("INSERT INTO stock_count (id, author_id, counted_at) VALUES (X'c1', X'b1', 1773489600000)")
            db.execSQL(
                "INSERT INTO stock_count_item (id, stock_count_id, product_id, quantity, note) " +
                    "VALUES (X'e1', X'c1', X'a1', 7, '2 trincadas')",
            )
            db.execSQL("INSERT INTO app_user (id, username, active) VALUES (X'b1', 'ana', 1)")
            db.execSQL(
                "INSERT INTO outbox (entity_type, entity_id, payload, author_id, created_at, status, rejection_reason) VALUES " +
                    "('PRODUCT', X'a1', '{\"name\":\"x\"}', X'b1', 1773489600000, 'REJECTED', 'NAME_REQUIRED'), " +
                    "('COUNT', X'c1', '{\"id\":\"c1\"}', X'b1', 1773489600001, 'PENDING', NULL)",
            )
            db.execSQL("INSERT INTO sync_cursor (cursor, id) VALUES ('c1', 1)")
        }

        helper.runMigrationsAndValidate(databasePath, 4, true, *DatabaseModule.migrations).use { db ->
            assertThat(db.rows("SELECT hex(id), name, package_type, units_per_package, updated_at, deleted_at FROM product"))
                .containsExactly("A1|Refrigerante|BOX|12|1773489600000|null")
            assertThat(db.rows("SELECT hex(id), hex(author_id), started_at, counted_at FROM stock_count"))
                .containsExactly("C1|B1|null|1773489600000")
            assertThat(db.rows("SELECT hex(id), hex(stock_count_id), hex(product_id), quantity, note FROM stock_count_item"))
                .containsExactly("E1|C1|A1|7|2 trincadas")
            assertThat(db.rows("SELECT hex(id), username, active FROM app_user")).containsExactly("B1|ana|1")
            assertThat(db.rows("SELECT id, entity_type, status, rejection_reason, payload FROM outbox")).containsExactly(
                "1|PRODUCT|REJECTED|NAME_REQUIRED|{\"name\":\"x\"}",
                "2|COUNT|PENDING|null|{\"id\":\"c1\"}",
            )
            assertThat(db.rows("SELECT cursor FROM sync_cursor")).isEmpty()
            for (table in listOf("stock_count_edit", "supplier_order", "supplier_order_item", "restaurant_settings", "count_draft")) {
                assertThat(db.rows("SELECT * FROM $table"), name = table).isEmpty()
            }
        }
    }

    /** Each row as its values joined by a bar. */
    private fun SupportSQLiteDatabase.rows(sql: String): List<String> = query(sql).use { cursor ->
        buildList {
            while (cursor.moveToNext()) {
                add((0 until cursor.columnCount).joinToString("|") { cursor.getString(it) ?: "null" })
            }
        }
    }

    private fun SupportSQLiteDatabase.firstString(sql: String): String? = query(sql).use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
}
