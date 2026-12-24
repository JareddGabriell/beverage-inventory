package app.beverageinventory.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The cursor of the last page pulled from the server, opaque to the app. It
 * lives in Room, not in DataStore, so a page and its cursor are saved in one
 * transaction. The table has a single row.
 */
@Entity(tableName = "sync_cursor")
data class SyncCursorEntity(
    val cursor: String,
    @PrimaryKey val id: Int = SINGLE_ROW,
) {
    companion object {
        const val SINGLE_ROW = 1
    }
}
