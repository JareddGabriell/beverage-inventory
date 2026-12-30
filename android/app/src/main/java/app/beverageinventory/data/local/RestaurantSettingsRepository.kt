package app.beverageinventory.data.local

import androidx.room.withTransaction
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.Json

/** The settings of the restaurant on this device, which only the manager changes (#133). */
class RestaurantSettingsRepository @Inject constructor(
    private val database: AppDatabase,
    private val outbox: OutboxWriter,
    private val json: Json,
) {
    /** The settings, or null until the manager saved them once on some phone. */
    fun observe(): Flow<RestaurantSettingsEntity?> = database.restaurantSettingsDao().observe()

    /**
     * Stores the header of the order message and queues it. [authorId] is the
     * signed-in user. Its updatedAt is handled as in [CatalogRepository.saveSupplier].
     */
    suspend fun save(orderHeader: String, updatedAt: Instant, authorId: UUID) = database.withTransaction {
        val stored = database.restaurantSettingsDao().updatedAt()
        val settings = RestaurantSettingsEntity(orderHeader, updatedAt.newerThan(stored))
        outbox.write(
            entityType = OutboxEntityType.SETTINGS,
            entityId = settings.id,
            payload = json.encodeToString(settings.toPayload()),
            authorId = authorId,
        ) {
            database.restaurantSettingsDao().upsert(settings)
        }
    }
}
