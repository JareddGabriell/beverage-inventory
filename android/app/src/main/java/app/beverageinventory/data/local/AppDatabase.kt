package app.beverageinventory.data.local

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

/**
 * The local database: the UI's source of truth, and the outbox of the changes
 * waiting to be sent (offline-sync.md). The tables follow the server's schema.
 *
 * LANDMINE: product.supplier_id, stock_count.author_id,
 * stock_count_item.product_id and the ids in the edits and the orders (#133)
 * have no foreign key, on purpose. Pull pages
 * follow the server's change sequence, and an edited supplier moves behind its
 * products, so a device can receive a product before its supplier. A foreign
 * key would reject that page, and the sync would never get past it.
 */
@Database(
    entities = [
        SupplierEntity::class,
        ProductEntity::class,
        StockCountEntity::class,
        StockCountItemEntity::class,
        StockCountEditEntity::class,
        CountDraftEntity::class,
        CountDraftItemEntity::class,
        SupplierOrderEntity::class,
        SupplierOrderItemEntity::class,
        RestaurantSettingsEntity::class,
        UserEntity::class,
        OutboxEntryEntity::class,
        SyncCursorEntity::class,
        PullStuckEntity::class,
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [
        // Adds sync_pull_stuck (#62).
        AutoMigration(from = 1, to = 2),
    ],
)
@TypeConverters(InstantConverter::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun supplierDao(): SupplierDao
    abstract fun productDao(): ProductDao
    abstract fun countDao(): CountDao
    abstract fun countDraftDao(): CountDraftDao
    abstract fun supplierOrderDao(): SupplierOrderDao
    abstract fun restaurantSettingsDao(): RestaurantSettingsDao
    abstract fun userDao(): UserDao
    abstract fun outboxDao(): OutboxDao
    abstract fun syncCursorDao(): SyncCursorDao
}
