package app.beverageinventory.data.sync

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.ProductPayload
import app.beverageinventory.data.local.SupplierPayload
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionRepository
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.json.Json

/** A change in the queue of this device, as the queue screen shows it (#62). */
data class QueuedChange(
    val id: Long,
    val type: OutboxEntityType,
    /**
     * The name of the supplier or product in the change. Null for a count,
     * which is of the whole stock, and when the phone cannot read the change.
     */
    val name: String?,
    /** Whether the change deletes the supplier or the product. */
    val deletion: Boolean,
    /** From the user directory, or the username of the session; null when this phone does not know the author. */
    val authorName: String?,
    val createdAt: Instant,
    /** The code of the server's reason; null while the change waits to be sent. */
    val rejectionReason: String?,
) {
    /** Leaves the names out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "QueuedChange(id=$id, type=$type)"
}

/** The queue of this device: what waits to be sent, what the server rejected, and since when the pull is stuck. */
data class DeviceQueue(
    val pending: List<QueuedChange>,
    val rejected: List<QueuedChange>,
    val pullStuckSince: Instant?,
)

/** The queue of this device, from Room, for the queue screen. It never changes the queue. */
class DeviceQueueRepository @Inject constructor(
    database: AppDatabase,
    sessions: SessionRepository,
    private val json: Json,
) {
    val queue: Flow<DeviceQueue> = combine(
        database.outboxDao().observeAll(),
        database.userDao().observeAll(),
        sessions.session,
        database.syncCursorDao().observeStuckSince(),
    ) { entries, users, session, stuckSince ->
        val names = Names(
            authors = users.associate { it.id to it.username },
            session = session,
        )
        val (pending, rejected) = entries.partition { it.status == OutboxStatus.PENDING }
        DeviceQueue(
            pending = pending.map { it.toChange(names) },
            rejected = rejected.map { it.toChange(names) },
            pullStuckSince = stuckSince,
        )
    }

    private fun OutboxEntryEntity.toChange(names: Names): QueuedChange {
        // An entry this build cannot read (queued by an older build, or a
        // damaged row) shows without a name: this screen must not fail on the
        // entries that sync could not handle.
        val (name, deletion) = try {
            nameAndDeletion()
        } catch (_: IllegalArgumentException) {
            null to false
        }
        return QueuedChange(
            id = id,
            type = entityType,
            name = name,
            deletion = deletion,
            authorName = names.authorOf(authorId),
            createdAt = createdAt,
            rejectionReason = rejectionReason,
        )
    }

    /** A SerializationException is an IllegalArgumentException. */
    private fun OutboxEntryEntity.nameAndDeletion(): Pair<String?, Boolean> = when (entityType) {
        OutboxEntityType.SUPPLIER -> json.decodeFromString<SupplierPayload>(payload).let { it.name to (it.deletedAt != null) }
        OutboxEntityType.PRODUCT -> json.decodeFromString<ProductPayload>(payload).let { it.name to (it.deletedAt != null) }
        OutboxEntityType.COUNT -> null to false
    }

    /** The usernames this phone knows. The signed-in user may not be in the directory yet: the session has theirs. */
    private class Names(val authors: Map<UUID, String>, val session: Session?) {
        fun authorOf(id: UUID): String? = authors[id] ?: session?.usernameOf(id)
    }
}
