package app.beverageinventory.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.Instant
import java.util.UUID

/** The settings of the restaurant (#133): one row, or none until the manager saves them once. */
@Entity(tableName = "restaurant_settings")
data class RestaurantSettingsEntity(
    /** What the message of every order starts with: free text of the manager. */
    @ColumnInfo(name = "order_header") val orderHeader: String,
    /** When the manager last changed them: last-write-wins compares it on the server. */
    @ColumnInfo(name = "updated_at") val updatedAt: Instant,
    @PrimaryKey val id: UUID = ID,
) {
    /** Leaves the header out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "RestaurantSettingsEntity(updatedAt=$updatedAt)"

    companion object {
        /**
         * LANDMINE: the one id that is not generated on the phone. The server
         * has the same constant (RestaurantSettings.java) and refuses any
         * other: with random ids, two phones would create two records.
         */
        val ID: UUID = UUID.fromString("3f0d5d1c-6c1e-4b7a-9a52-7a1f0c9e2b64")
    }
}
