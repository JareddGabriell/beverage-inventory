package app.beverageinventory.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Counts of the whole stock, package types and usernames (#118).
 *
 * Written by hand and not as an AutoMigration, because the type of each
 * product comes from its units, with the rule of the server's V7, and because
 * the cursor has to go.
 *
 * LANDMINE: DROP COLUMN needs SQLite 3.35 and RENAME COLUMN 3.25, and Android 8
 * (minSdk 26) has 3.18, so the tables that lose or rename a column are built
 * again. The SQLite of a test on a newer Android would not show the failure.
 * Room turns the foreign keys on only after the migrations, so stock_count can
 * be dropped while stock_count_item refers to it by name.
 */
internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        // The default only fills the rows of now: the entity has none.
        db.execSQL("ALTER TABLE product ADD COLUMN package_type TEXT NOT NULL DEFAULT 'BOX'")
        db.execSQL("UPDATE product SET package_type = 'UNIT' WHERE units_per_package = 1")

        db.execSQL(
            "CREATE TABLE new_stock_count (id BLOB NOT NULL, author_id BLOB NOT NULL, counted_at INTEGER NOT NULL, " +
                "PRIMARY KEY(id))",
        )
        db.execSQL("INSERT INTO new_stock_count (id, author_id, counted_at) SELECT id, author_id, counted_at FROM stock_count")
        db.execSQL("DROP TABLE stock_count")
        db.execSQL("ALTER TABLE new_stock_count RENAME TO stock_count")

        // The names stand in for the usernames until the next pull, which
        // starts from the beginning: those rows did not change on the server,
        // so no pull from the old cursor would bring them.
        db.execSQL("CREATE TABLE new_app_user (id BLOB NOT NULL, username TEXT NOT NULL, active INTEGER NOT NULL, PRIMARY KEY(id))")
        db.execSQL("INSERT INTO new_app_user (id, username, active) SELECT id, name, active FROM app_user")
        db.execSQL("DROP TABLE app_user")
        db.execSQL("ALTER TABLE new_app_user RENAME TO app_user")
        db.execSQL("DELETE FROM sync_cursor")
    }
}
