package app.beverageinventory.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * The reports (#133): the start of a count, and the tables of the draft, the
 * edits, the orders and the settings. It only adds: every count, product and
 * outbox entry stays as it is.
 *
 * Written by hand and not as an AutoMigration, because the cursor has to go.
 */
internal val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE stock_count ADD COLUMN started_at INTEGER")

        db.execSQL(
            "CREATE TABLE stock_count_edit (id BLOB NOT NULL, stock_count_id BLOB NOT NULL, product_id BLOB NOT NULL, " +
                "author_id BLOB NOT NULL, old_quantity INTEGER, new_quantity INTEGER NOT NULL, edited_at INTEGER NOT NULL, " +
                "PRIMARY KEY(id))",
        )
        db.execSQL(
            "CREATE INDEX index_stock_count_edit_stock_count_id_product_id ON stock_count_edit (stock_count_id, product_id)",
        )
        db.execSQL("CREATE INDEX index_stock_count_edit_product_id ON stock_count_edit (product_id)")

        db.execSQL(
            "CREATE TABLE supplier_order (id BLOB NOT NULL, stock_count_id BLOB NOT NULL, supplier_id BLOB NOT NULL, " +
                "author_id BLOB NOT NULL, ordered_at INTEGER NOT NULL, message TEXT NOT NULL, PRIMARY KEY(id))",
        )
        db.execSQL("CREATE INDEX index_supplier_order_stock_count_id ON supplier_order (stock_count_id)")
        db.execSQL(
            "CREATE TABLE supplier_order_item (supplier_order_id BLOB NOT NULL, product_id BLOB NOT NULL, " +
                "packages INTEGER NOT NULL, package_type TEXT NOT NULL, units_per_package INTEGER NOT NULL, " +
                "PRIMARY KEY(supplier_order_id, product_id), " +
                "FOREIGN KEY(supplier_order_id) REFERENCES supplier_order(id) ON UPDATE NO ACTION ON DELETE NO ACTION)",
        )

        db.execSQL(
            "CREATE TABLE restaurant_settings (order_header TEXT NOT NULL, updated_at INTEGER NOT NULL, " +
                "id BLOB NOT NULL, PRIMARY KEY(id))",
        )

        db.execSQL("CREATE TABLE count_draft (author_id BLOB NOT NULL, started_at INTEGER NOT NULL, PRIMARY KEY(author_id))")
        db.execSQL(
            "CREATE TABLE count_draft_item (author_id BLOB NOT NULL, product_id BLOB NOT NULL, units TEXT NOT NULL, " +
                "note TEXT, PRIMARY KEY(author_id, product_id), " +
                "FOREIGN KEY(author_id) REFERENCES count_draft(author_id) ON UPDATE NO ACTION ON DELETE CASCADE)",
        )

        // LANDMINE: a build before this one leaves out the types it does not
        // know, and still moves its cursor past them. From the old cursor,
        // this phone would never get the edits, orders and settings it skipped.
        db.execSQL("DELETE FROM sync_cursor")
    }
}
