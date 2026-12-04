package app.beverageinventory.probe

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Test-only Room entity. The probe database proves the Room test wiring
 * (in-memory database, schema export, MigrationTestHelper) until the app has
 * its own database. It is not part of the app.
 */
@Entity(tableName = "probe")
data class ProbeEntity(
    @PrimaryKey val id: String,
    val name: String,
    // Added in version 2 (MIGRATION_1_2).
    @ColumnInfo(name = "deleted_at") val deletedAt: Long? = null,
)
