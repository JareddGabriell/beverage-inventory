package app.beverageinventory.data.sync

import androidx.room.withTransaction
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountEditPayload
import app.beverageinventory.data.local.CountPayload
import app.beverageinventory.data.local.OrderPayload
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionRepository
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What a run of the sender ended with. */
enum class SendResult {
    /** Nothing is left that the signed-in user can send now. */
    Done,

    /** The server did not acknowledge everything it was sent. */
    TryAgain,
}

/**
 * Whether this entry stays in the queue while [user] is signed in, on a phone
 * that more than one person uses. The server goes by the sender, so it would
 * refuse the entry for good (#59, #133).
 *
 * The app offers catalog edits to the manager only, so someone else's edit is
 * the manager's. An edit of [user] is sent, and the server decides. The edit
 * of a count goes with its author too, but the manager can always send it.
 */
internal fun OutboxEntryEntity.waitsForManager(user: Session): Boolean = !user.isManager && when (entityType) {
    OutboxEntityType.COUNT -> false
    OutboxEntityType.SUPPLIER, OutboxEntityType.PRODUCT, OutboxEntityType.COUNT_EDIT -> authorId.toString() != user.userId
    OutboxEntityType.ORDER, OutboxEntityType.SETTINGS -> true
}

/**
 * Sends the outbox to the server. An entry leaves the queue only when the
 * server acknowledged it, so a lost answer means that it is sent again, and
 * the server answers duplicate (offline-sync.md). Only the worker calls this.
 */
@Singleton
class OutboxSender @Inject constructor(
    private val database: AppDatabase,
    private val sessions: SessionRepository,
    private val api: SyncApi,
    private val json: Json,
) {
    private val oneRunAtATime = Mutex()
    private val sendingNow = MutableStateFlow(false)

    /** Whether entries are on their way to the server. */
    val sending: StateFlow<Boolean> = sendingNow.asStateFlow()

    private val waitingEntries = MutableStateFlow(emptySet<Long>())

    /**
     * The ids of the counts, and of the edits of counts, that the server
     * refused because a catalog edit of this queue waits for the manager. They
     * wait with it.
     */
    val entriesWaitingForManager: StateFlow<Set<Long>> = waitingEntries.asStateFlow()

    /**
     * Sends what the signed-in user can send, oldest first. With nobody signed
     * in there is nothing to do: the next login starts a new run.
     */
    suspend fun send(): SendResult = oneRunAtATime.withLock {
        val user = sessions.session.first() ?: return SendResult.Done
        val (waiting, ready) = database.outboxDao().pending().partition { it.waitsForManager(user) }
        if (ready.isEmpty()) return SendResult.Done
        val hold = Hold(waiting.mapTo(HashSet()) { it.entityId.toString() })
        sendingNow.value = true
        try {
            val allSettled = ready.chunked(MAX_ITEMS).all { push(it, user, hold) }
            // A run that stopped early says nothing about the entries it did not reach.
            waitingEntries.update { before -> if (allSettled) hold.entries else before + hold.entries }
            if (allSettled) SendResult.Done else SendResult.TryAgain
        } finally {
            sendingNow.value = false
        }
    }

    /** Sends one [batch]. False when an entry of it has to be sent again soon. */
    private suspend fun push(batch: List<OutboxEntryEntity>, user: Session, hold: Hold): Boolean {
        val request = PushRequest(
            version = PAYLOAD_VERSION,
            items = batch.map { PushItem(it.entityType.name, json.parseToJsonElement(it.payload).jsonObject) },
        )
        val results = try {
            api.push(request).results
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // No connection, an error status, or a body that does not decode
            // (a captive portal answering with HTML, for example).
            return false
        }
        // LANDMINE: when the user changes during the call, the request may
        // have gone with the token of the next one (SessionRepository.refresh),
        // and a refusal says nothing about the user who started it.
        val sameUser = sessions.session.first()?.userId == user.userId
        val settled = database.withTransaction {
            batch.zip(results).count { (entry, result) -> settle(entry, result, sameUser, hold) }
        }
        return settled == batch.size
    }

    /** Applies the [result] of an [entry]. False when the entry has to be sent again soon. */
    private suspend fun settle(
        entry: OutboxEntryEntity,
        result: PushResult,
        sameUser: Boolean,
        hold: Hold,
    ): Boolean {
        if (result.type != entry.entityType.name || result.id != entry.entityId.toString()) return false
        when (result.result) {
            "applied", "duplicate" -> database.outboxDao().delete(entry.id)
            "stale" -> {
                database.outboxDao().delete(entry.id)
                if (entry.isStillShown()) database.syncCursorDao().clear()
            }
            "forbidden", "invalid" -> when {
                !sameUser -> return false
                // Stays pending: it goes again on every run, and is accepted
                // after the manager signs in and sends the catalog edit.
                result.reason == MISSING_PRODUCT && entry.namesAnyOf(hold.catalogIds) -> hold.entries += entry.id
                // The count is in this queue, so the server gets it later. A
                // count that was refused never goes, and its edit is refused too.
                result.reason == MISSING_COUNT && entry.pendingCount() != null -> {
                    if (entry.pendingCount() !in hold.entries) return false
                    hold.entries += entry.id
                }
                else -> {
                    database.outboxDao().reject(entry.id, result.reason ?: result.result)
                    if (entry.isStillShown()) database.syncCursorDao().clear()
                }
            }
            else -> return false
        }
        return true
    }

    /**
     * Whether this refused change is what the phone still shows: the
     * stored row has its updatedAt. A later edit made here, or a newer version
     * pulled from the server, changed that. The server's row did not change,
     * so no pull from the cursor sends it again: the cursor is cleared, and the
     * pull of the same cycle starts from the beginning (#60). The row stays
     * until then: the server may have it (offline-sync.md). Counts, their
     * edits and the orders are append-only and stay as they are.
     */
    private suspend fun OutboxEntryEntity.isStillShown(): Boolean {
        val stored = when (entityType) {
            OutboxEntityType.SUPPLIER -> database.supplierDao().updatedAt(entityId)
            OutboxEntityType.PRODUCT -> database.productDao().updatedAt(entityId)
            OutboxEntityType.SETTINGS -> database.restaurantSettingsDao().updatedAt()
            OutboxEntityType.COUNT, OutboxEntityType.COUNT_EDIT, OutboxEntityType.ORDER -> return false
        }
        val refused = json.parseToJsonElement(payload).jsonObject["updatedAt"]?.jsonPrimitive?.content?.let(Instant::parse)
        return stored != null && stored == refused
    }

    /**
     * Whether this is a count, or the edit of one, of a product in [ids]. An
     * order goes only while the manager is signed in, and then nothing waits.
     */
    private fun OutboxEntryEntity.namesAnyOf(ids: Set<String>): Boolean = when (entityType) {
        OutboxEntityType.COUNT -> json.decodeFromString<CountPayload>(payload).items.any { it.productId in ids }
        OutboxEntityType.COUNT_EDIT -> json.decodeFromString<CountEditPayload>(payload).productId in ids
        OutboxEntityType.SUPPLIER, OutboxEntityType.PRODUCT, OutboxEntityType.ORDER, OutboxEntityType.SETTINGS -> false
    }

    /** The entry of the count of this edit or order, while it is still to be sent. */
    private suspend fun OutboxEntryEntity.pendingCount(): Long? {
        val countId = when (entityType) {
            OutboxEntityType.COUNT_EDIT -> json.decodeFromString<CountEditPayload>(payload).countId
            OutboxEntityType.ORDER -> json.decodeFromString<OrderPayload>(payload).countId
            else -> return null
        }
        return database.outboxDao().pendingCountEntry(UUID.fromString(countId))
    }

    /** What one run leaves for the manager: the ids of what it did not send, and the [entries] that need them. */
    private class Hold(val catalogIds: Set<String>, val entries: MutableSet<Long> = mutableSetOf())

    private companion object {
        /** The server refuses a push with more items than this. */
        const val MAX_ITEMS = 200

        /** Why the server refuses a count of a product it did not get yet (PushReason). */
        const val MISSING_PRODUCT = "UNKNOWN_PRODUCT"

        /** Why the server refuses an edit or an order of a count it did not get yet (PushReason). */
        const val MISSING_COUNT = "UNKNOWN_COUNT"
    }
}
