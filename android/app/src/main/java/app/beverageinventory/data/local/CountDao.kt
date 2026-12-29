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

    /** Whether the count is on this device. */
    @Query("SELECT EXISTS(SELECT 1 FROM stock_count WHERE id = :id)")
    suspend fun isStored(id: UUID): Boolean

    /**
     * Every count with its items, newest first.
     *
     * LANDMINE: a count may name a product that is not stored: one created
     * here, rejected and removed after a pull from the start (#60). The count
     * stays, because counts are append-only.
     */
    @Transaction
    @Query("SELECT * FROM stock_count ORDER BY counted_at DESC, id")
    fun observeAll(): Flow<List<CountWithItems>>

    /**
     * The latest count of each product, products deleted or never counted
     * left out. Of two counts made at the same time, it is the
     * one the history ([observeSummaries]) lists first.
     */
    @Query(LAST_COUNTS)
    fun observeLastCounts(): Flow<List<LastCount>>

    /** Every count as the history lists it, in the order of [observeAll]. */
    @Query("$COUNT_SUMMARY ORDER BY c.counted_at DESC, c.id")
    fun observeSummaries(): Flow<List<CountSummary>>

    /** One count as the history lists it, or null when it is not on this device. */
    @Query("$COUNT_SUMMARY WHERE c.id = :id")
    fun observeSummary(id: UUID): Flow<CountSummary?>

    /** The items of a count by product name, those of products that are not stored last. */
    // LANDMINE: COLLATE LOCALIZED needs Android's own SQLite (see SupplierDao).
    @Query(
        "SELECT i.id, p.name AS product_name, i.quantity, i.note " +
            "FROM stock_count_item i LEFT JOIN product p ON p.id = i.product_id WHERE i.stock_count_id = :countId " +
            "ORDER BY p.name IS NULL, p.name COLLATE LOCALIZED, i.id",
    )
    fun observeLines(countId: UUID): Flow<List<CountLine>>

    /** The items of a count in the same order, each with its product, a deleted one included. */
    @Transaction
    @Query(
        "SELECT i.* FROM stock_count_item i LEFT JOIN product p ON p.id = i.product_id WHERE i.stock_count_id = :countId " +
            "ORDER BY p.name IS NULL, p.name COLLATE LOCALIZED, i.id",
    )
    fun observeItems(countId: UUID): Flow<List<CountItemWithProduct>>
}

/**
 * A count with the username of its author, null while the directory of this
 * phone does not have them.
 */
private const val COUNT_SUMMARY =
    "SELECT c.id, c.author_id, u.username AS author_name, c.counted_at, " +
        "(SELECT COUNT(*) FROM stock_count_item i WHERE i.stock_count_id = c.id) AS item_count, " +
        "EXISTS(SELECT 1 FROM stock_count_item i WHERE i.stock_count_id = c.id AND i.note IS NOT NULL) AS has_notes " +
        "FROM stock_count c LEFT JOIN app_user u ON u.id = c.author_id"

/** The latest count of each product that is not deleted. */
// LANDMINE: no window function (ROW_NUMBER): the SQLite of Android 8 to 10 has none.
private const val LAST_COUNTS =
    "SELECT i.product_id, i.quantity, c.counted_at FROM product p " +
        "JOIN stock_count_item i ON i.id = (" +
        "SELECT own.id FROM stock_count_item own JOIN stock_count of_own ON of_own.id = own.stock_count_id " +
        "WHERE own.product_id = p.id ORDER BY of_own.counted_at DESC, of_own.id LIMIT 1) " +
        "JOIN stock_count c ON c.id = i.stock_count_id " +
        "WHERE p.deleted_at IS NULL"
