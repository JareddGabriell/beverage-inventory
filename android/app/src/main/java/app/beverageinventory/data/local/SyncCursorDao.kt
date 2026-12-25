package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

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
}
