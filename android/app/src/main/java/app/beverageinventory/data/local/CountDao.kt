package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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
}
