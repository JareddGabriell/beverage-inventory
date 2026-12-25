package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** Counts are append-only (offline-sync.md): this DAO never gets an update or a delete. */
@Dao
interface CountDao {

    /** Fails when the count, or one of its items, is already stored. */
    @Insert
    suspend fun insert(count: StockCountEntity, items: List<StockCountItemEntity>)

    /**
     * A count from the server: one already stored, sent by this phone for
     * example, is the same count and is left as it is.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(count: StockCountEntity, items: List<StockCountItemEntity>)

    /**
     * Every count with its items, newest first.
     *
     * LANDMINE: a count may name a supplier or product that is not stored: a
     * product pulled before its supplier (AppDatabase), or a supplier created
     * here, rejected and removed after a pull from the start (#60). The count
     * stays, because counts are append-only.
     */
    @Transaction
    @Query("SELECT * FROM stock_count ORDER BY counted_at DESC, id")
    fun observeAll(): Flow<List<CountWithItems>>

    /**
     * The latest count of each product of a supplier, products deleted or
     * never counted left out. Of two counts made at the same time, it is the
     * one [observeAll] lists first.
     */
    // LANDMINE: no window function (ROW_NUMBER): the SQLite of Android 8 to 10 has none.
    @Query(
        "SELECT i.product_id, i.quantity, c.counted_at FROM product p " +
            "JOIN stock_count_item i ON i.id = (" +
            "SELECT own.id FROM stock_count_item own JOIN stock_count of_own ON of_own.id = own.stock_count_id " +
            "WHERE own.product_id = p.id ORDER BY of_own.counted_at DESC, of_own.id LIMIT 1) " +
            "JOIN stock_count c ON c.id = i.stock_count_id " +
            "WHERE p.supplier_id = :supplierId AND p.deleted_at IS NULL",
    )
    fun observeLastCounts(supplierId: UUID): Flow<List<LastCount>>
}
