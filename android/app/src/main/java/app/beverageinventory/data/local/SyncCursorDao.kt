package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import java.time.Instant
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncCursorDao {

    @Upsert
    suspend fun save(cursor: SyncCursorEntity)

    /** Makes the next pull start from the beginning. */
    @Query("DELETE FROM sync_cursor")
    suspend fun clear()

    /** The cursor of the last page, or null before the first pull. */
    @Query("SELECT cursor FROM sync_cursor")
    suspend fun current(): String?

    /** Records that the pull is stuck. A pull that was stuck already keeps the time it got stuck. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markStuck(stuck: PullStuckEntity)

    /** A pull finished: it is not stuck. */
    @Query("DELETE FROM sync_pull_stuck")
    suspend fun clearStuck()

    /** Since when the pull is stuck, or null while it is not. */
    @Query("SELECT stuck_since FROM sync_pull_stuck")
    fun observeStuckSince(): Flow<Instant?>
}
