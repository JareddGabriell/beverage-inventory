package app.beverageinventory.data.sync

import androidx.room.withTransaction
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountPayload
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionRepository
import java.time.Instant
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
 * Whether this entry stays in the queue while [user] is signed in: a catalog
 * edit of someone else, on a phone where staff is signed in. The server goes
 * by the sender, so it would refuse the manager's edit for good (#59).
 *
 * The app offers catalog edits to the manager only, so someone else's edit is
 * the manager's. An edit of [user] is sent, and the server decides.
 */
internal fun OutboxEntryEntity.waitsForManager(user: Session): Boolean =
    entityType != OutboxEntityType.COUNT && !user.isManager && authorId.toString() != user.userId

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

    private val waitingCounts = MutableStateFlow(emptySet<Long>())

    /**
     * The ids of the counts that the server refused because a catalog edit of
     * this queue waits for the manager. They wait with it.
     */
    val countsWaitingForManager: StateFlow<Set<Long>> = waitingCounts.asStateFlow()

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
            // A run that stopped early says nothing about the counts it did not reach.
            waitingCounts.update { before -> if (allSettled) hold.counts else before + hold.counts }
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
                result.reason in MISSING_CATALOG && entry.countsAnyOf(hold.catalogIds) -> hold.counts += entry.id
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
     * Whether this refused catalog edit is what the phone still shows: the
     * stored row has its updatedAt. A later edit made here, or a newer version
     * pulled from the server, changed that. The server's row did not change,
     * so no pull from the cursor sends it again: the cursor is cleared, and the
     * pull of the same cycle starts from the beginning (#60). The row stays
     * until then: the server may have it (offline-sync.md). Counts are
     * append-only and stay as they are.
     */
    private suspend fun OutboxEntryEntity.isStillShown(): Boolean {
        val stored = when (entityType) {
            OutboxEntityType.SUPPLIER -> database.supplierDao().updatedAt(entityId)
            OutboxEntityType.PRODUCT -> database.productDao().updatedAt(entityId)
            OutboxEntityType.COUNT -> return false
        }
        val refused = json.parseToJsonElement(payload).jsonObject["updatedAt"]?.jsonPrimitive?.content?.let(Instant::parse)
        return stored != null && stored == refused
    }

    /** Whether this is a count whose supplier, or one of its products, is in [ids]. */
    private fun OutboxEntryEntity.countsAnyOf(ids: Set<String>): Boolean {
        if (entityType != OutboxEntityType.COUNT) return false
        val count = json.decodeFromString<CountPayload>(payload)
        return count.supplierId in ids || count.items.any { it.productId in ids }
    }

    /** What one run leaves for the manager: the catalog edits it did not send, and the [counts] that need them. */
    private class Hold(val catalogIds: Set<String>, val counts: MutableSet<Long> = mutableSetOf())

    private companion object {
        /** The server refuses a push with more items than this. */
        const val MAX_ITEMS = 200

        /** Why the server refuses a count whose catalog edits it did not get yet (PushReason). */
        val MISSING_CATALOG = setOf("UNKNOWN_SUPPLIER", "UNKNOWN_PRODUCT", "PRODUCT_OF_ANOTHER_SUPPLIER")
    }
}
