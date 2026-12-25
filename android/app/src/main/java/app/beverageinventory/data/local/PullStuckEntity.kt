package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant

/**
 * That the pull cannot get past a page, since [stuckSince] (#62). The table
 * holds its single row only while the pull is stuck: the run that finishes a
 * pull deletes it. It lives in Room, so the screens observe it and it
 * survives the process.
 */
@Entity(tableName = "sync_pull_stuck")
data class PullStuckEntity(
    @ColumnInfo(name = "stuck_since") val stuckSince: Instant,
    @PrimaryKey val id: Int = SINGLE_ROW,
) {
    companion object {
        const val SINGLE_ROW = 1
    }
}
