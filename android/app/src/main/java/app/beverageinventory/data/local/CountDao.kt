package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import java.time.Instant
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

    /** Fails when the edit is already stored. */
    @Insert
    suspend fun insertEdit(edit: StockCountEditEntity)

    /** An edit from the server: one already stored is the same edit and is left as it is. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEditIfAbsent(edit: StockCountEditEntity)

    /**
     * When the newest edit of a product in a count was made, or null when it
     * has none. One that the server refused is left out: its time may be the
     * reason, and the next edit would take it over.
     */
    @Query(
        "SELECT MAX(e.edited_at) FROM stock_count_edit e " +
            "WHERE e.stock_count_id = :countId AND e.product_id = :productId AND NOT $REFUSED",
    )
    suspend fun newestEditAt(countId: UUID, productId: UUID): Instant?

    /** Read it with [observeLastCounts], which gives the current units. */
    @Query(LAST_COUNTS)
    fun observeLastCountRows(): Flow<List<LastCountRow>>

    /** Every count as the history lists it, in the order of [observeAll]. */
    @Query("$COUNT_SUMMARY ORDER BY c.counted_at DESC, c.id")
    fun observeSummaries(): Flow<List<CountSummary>>

    /** One count as the history lists it, or null when it is not on this device. */
    @Query("$COUNT_SUMMARY WHERE c.id = :id")
    fun observeSummary(id: UUID): Flow<CountSummary?>

    /** Every edit of a count, newest first in the order of CurrentUnits, those the server refused included. */
    @Query(COUNT_EDITS)
    fun observeEdits(countId: UUID): Flow<List<EditSummary>>

    /** Read it with [observeLines], which gives the current units. */
    // LANDMINE: COLLATE LOCALIZED needs Android's own SQLite (see SupplierDao).
    @Transaction
    @Query(COUNT_LINES)
    fun observeLineRows(countId: UUID): Flow<List<CountLineRow>>
}

/** Whether the server refused the edit e. Only the outbox of this phone knows. */
private const val REFUSED =
    "EXISTS(SELECT 1 FROM outbox o WHERE o.entity_type = 'COUNT_EDIT' AND o.entity_id = e.id AND o.status = 'REJECTED')"

/**
 * A count with the username of its author, null while the directory of this
 * phone does not have them, and its number of products, those an edit added
 * included.
 */
private const val COUNT_SUMMARY =
    "SELECT c.id, c.author_id, u.username AS author_name, c.started_at, c.counted_at, " +
        "EXISTS(SELECT 1 FROM stock_count_edit e WHERE e.stock_count_id = c.id AND NOT $REFUSED) AS edited, " +
        "(SELECT COUNT(*) FROM stock_count_item i WHERE i.stock_count_id = c.id) + " +
        "(SELECT COUNT(DISTINCT e.product_id) FROM stock_count_edit e WHERE e.stock_count_id = c.id AND NOT $REFUSED " +
        "AND NOT EXISTS(SELECT 1 FROM stock_count_item i WHERE i.stock_count_id = c.id AND i.product_id = e.product_id)) " +
        "AS item_count, " +
        "EXISTS(SELECT 1 FROM stock_count_item i WHERE i.stock_count_id = c.id AND i.note IS NOT NULL) AS has_notes " +
        "FROM stock_count c LEFT JOIN app_user u ON u.id = c.author_id"

/**
 * The edits of a count with their names, null where this phone does not have
 * them, and with their outbox entry. The outbox keeps an entry until the
 * server acknowledges it, so an edit without one is on the server.
 */
private const val COUNT_EDITS =
    "SELECT e.id, p.name AS product_name, e.author_id, u.username AS author_name, e.old_quantity, e.new_quantity, " +
        "e.edited_at, o.status, o.rejection_reason FROM stock_count_edit e " +
        "LEFT JOIN product p ON p.id = e.product_id " +
        "LEFT JOIN app_user u ON u.id = e.author_id " +
        "LEFT JOIN outbox o ON o.entity_type = 'COUNT_EDIT' AND o.entity_id = e.id " +
        "WHERE e.stock_count_id = :countId ORDER BY e.edited_at DESC, e.id DESC"

/** The columns of an EditRow, all null for a product without an edit. */
private const val EDIT_COLUMNS = "e.id AS edit_id, e.new_quantity AS edit_units, e.edited_at AS edit_edited_at, " +
    "CASE WHEN e.id IS NOT NULL THEN $REFUSED END AS edit_refused"

/** The products of a count, by name, those this phone does not have last. */
private const val COUNT_LINES =
    "SELECT l.product_id, l.counted, l.note, $EDIT_COLUMNS FROM (" +
        "SELECT product_id, quantity AS counted, note FROM stock_count_item WHERE stock_count_id = :countId " +
        "UNION ALL SELECT DISTINCT added.product_id, NULL, NULL FROM stock_count_edit added " +
        "WHERE added.stock_count_id = :countId AND NOT EXISTS(SELECT 1 FROM stock_count_item i " +
        "WHERE i.stock_count_id = :countId AND i.product_id = added.product_id)) l " +
        "LEFT JOIN stock_count_edit e ON e.stock_count_id = :countId AND e.product_id = l.product_id " +
        "LEFT JOIN product p ON p.id = l.product_id " +
        "ORDER BY p.name IS NULL, p.name COLLATE LOCALIZED, l.product_id"

/** The latest count of each product that is not deleted. */
// LANDMINE: no window function (ROW_NUMBER): the SQLite of Android 8 to 10 has none.
private const val LAST_COUNTS =
    "SELECT p.id AS product_id, i.quantity AS counted, c.counted_at, $EDIT_COLUMNS FROM product p " +
        "JOIN stock_count c ON c.id = (" +
        "SELECT own.id FROM stock_count own WHERE own.id IN (" +
        "SELECT stock_count_id FROM stock_count_item WHERE product_id = p.id " +
        "UNION ALL SELECT e.stock_count_id FROM stock_count_edit e WHERE e.product_id = p.id AND NOT $REFUSED) " +
        "ORDER BY own.counted_at DESC, own.id LIMIT 1) " +
        "LEFT JOIN stock_count_item i ON i.stock_count_id = c.id AND i.product_id = p.id " +
        "LEFT JOIN stock_count_edit e ON e.stock_count_id = c.id AND e.product_id = p.id " +
        "WHERE p.deleted_at IS NULL"
