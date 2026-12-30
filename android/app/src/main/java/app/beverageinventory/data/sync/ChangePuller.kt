package app.beverageinventory.data.sync

import androidx.room.withTransaction
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountEditPayload
import app.beverageinventory.data.local.CountItemPayload
import app.beverageinventory.data.local.CountPayload
import app.beverageinventory.data.local.OrderItemPayload
import app.beverageinventory.data.local.OrderPayload
import app.beverageinventory.data.local.OutboxEntityType
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.ProductEntity
import app.beverageinventory.data.local.ProductPayload
import app.beverageinventory.data.local.PullStuckEntity
import app.beverageinventory.data.local.RestaurantSettingsEntity
import app.beverageinventory.data.local.SettingsPayload
import app.beverageinventory.data.local.StockCountEditEntity
import app.beverageinventory.data.local.StockCountEntity
import app.beverageinventory.data.local.StockCountItemEntity
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.local.SupplierOrderEntity
import app.beverageinventory.data.local.SupplierOrderItemEntity
import app.beverageinventory.data.local.SupplierPayload
import app.beverageinventory.data.local.SyncCursorEntity
import app.beverageinventory.data.local.UserEntity
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.domain.PackageType
import java.time.Clock
import java.time.Instant
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import retrofit2.HttpException

/** What a run of the puller ended with. */
enum class PullResult {
    /** The server had nothing left after the last page. */
    Done,

    /** A page did not arrive, or could not be applied. Whether that is stuck is kept in Room (#62). */
    TryAgain,
}

/**
 * Applies the server's changes to Room, page by page (offline-sync.md). Only
 * the worker calls this, after the outbox was sent.
 */
@Singleton
class ChangePuller @Inject constructor(
    private val database: AppDatabase,
    private val sessions: SessionRepository,
    private val api: SyncApi,
    private val json: Json,
    private val clock: Clock,
) {
    /** Pulls until the server has nothing left. With nobody signed in there is nothing to do. */
    suspend fun pull(): PullResult {
        if (sessions.session.first() == null) return PullResult.Done
        while (true) {
            val since = database.syncCursorDao().current()
            val page = try {
                api.pull(PAYLOAD_VERSION, since)
            } catch (e: CancellationException) {
                throw e
            } catch (e: HttpException) {
                if (since == null || !e.refusesTheCursor()) {
                    // Any other 400 (a payload version the server no longer
                    // takes) is the answer of every run that follows.
                    return if (e.code() == BAD_REQUEST) stuck(since) else PullResult.TryAgain
                }
                // A cursor the server did not issue (decided in #58): drop it
                // and pull from the start, unless another run moved it already.
                if (!guarded { if (database.syncCursorDao().current() == since) database.syncCursorDao().clear() }) {
                    return PullResult.TryAgain
                }
                continue
            } catch (_: Exception) {
                // LANDMINE: a body that does not decode lands here too, and is
                // not stuck: Wi-Fi with a captive portal answers 200 with HTML.
                // Recording it would tell of a stuck pull on every such network.
                return PullResult.TryAgain
            }
            var saved = false
            // A change this build cannot read, or a write that failed: nothing
            // of the page is kept, and the cursor stays on the page before.
            val written = guarded {
                // Another run moved the cursor while this page was on its way,
                // or the sender cleared it after a refused edit: the page is
                // dropped, and the next one starts from there.
                if (database.syncCursorDao().current() == since) {
                    page.changes.forEach { apply(it) }
                    database.syncCursorDao().save(SyncCursorEntity(page.cursor))
                    if (!page.hasMore) removeNeverSynced()
                    // Past the place it stopped at, or at the end: the changes arrive again.
                    if (!page.hasMore || page.cursor != since) database.syncCursorDao().clearStuck()
                    saved = true
                }
            }
            when {
                !written -> return stuck(since)
                !saved -> continue
                !page.hasMore -> return PullResult.Done
                // More to come from the same place would be asked for forever.
                page.cursor == since -> return stuck(since)
            }
        }
    }

    /**
     * Records that the pull cannot get past where it is, for the screens
     * (#62): every run would stop there again. A lost connection is not
     * recorded. The run still ends to be tried again, like any other.
     *
     * Only on the cursor [since] the run stopped at: another run may have
     * moved it meanwhile, and then this one says nothing about where the pull
     * is now.
     */
    private suspend fun stuck(since: String?): PullResult {
        guarded {
            if (database.syncCursorDao().current() == since) {
                database.syncCursorDao().markStuck(PullStuckEntity(clock.instant()))
            }
        }
        return PullResult.TryAgain
    }

    /** Runs [write] in one transaction. False when it failed, and nothing of it was kept. */
    private suspend fun guarded(write: suspend () -> Unit): Boolean = try {
        database.withTransaction { write() }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    /**
     * Whether this refusal is about the cursor: a 400 problem that names no
     * invalid field. A 400 of Bean Validation lists them (the version of a
     * build the server no longer takes, for example), and then the cursor is
     * fine and stays.
     */
    private fun HttpException.refusesTheCursor(): Boolean {
        if (code() != BAD_REQUEST) return false
        val problem = try {
            response()?.errorBody()?.string()?.let { json.parseToJsonElement(it).jsonObject }
        } catch (_: Exception) {
            null
        } ?: return false
        return (problem["errors"] as? JsonArray).isNullOrEmpty()
    }

    /**
     * After a pull from the start ends, the stored rows that still show an
     * edit the server rejected are rows it does not have: that pull would have
     * replaced them with its version. They were created here and never
     * synced, so they go (#60).
     *
     * It holds because the sender clears the cursor when it rejects an edit
     * that the phone shows, and a page is saved only on the cursor it was
     * asked with: the last page of any pull after that rejection belongs to a
     * pull that started from the beginning after it. On a phone that never
     * pulled, the first pull starts from the beginning too.
     */
    private suspend fun removeNeverSynced() {
        for (entry in database.outboxDao().rejectedReplacements()) {
            when (entry.entityType) {
                OutboxEntityType.SUPPLIER -> if (database.supplierDao().updatedAt(entry.entityId) == entry.updatedAt()) {
                    database.supplierDao().deleteNeverSynced(entry.entityId)
                }
                OutboxEntityType.PRODUCT -> if (database.productDao().updatedAt(entry.entityId) == entry.updatedAt()) {
                    database.productDao().deleteNeverSynced(entry.entityId)
                }
                OutboxEntityType.SETTINGS -> if (database.restaurantSettingsDao().updatedAt() == entry.updatedAt()) {
                    database.restaurantSettingsDao().deleteNeverSynced()
                }
                OutboxEntityType.COUNT, OutboxEntityType.COUNT_EDIT, OutboxEntityType.ORDER -> Unit
            }
        }
    }

    private suspend fun apply(change: PulledChange) {
        when (change.type) {
            "USER" -> database.userDao().upsert(json.decodeFromJsonElement<UserPayload>(change.payload).toEntity())
            "SUPPLIER" -> {
                val supplier = json.decodeFromJsonElement<SupplierPayload>(change.payload).toEntity()
                val local = database.supplierDao().updatedAt(supplier.id)
                if (!keepsLocalEdit(OutboxEntityType.SUPPLIER, supplier.id, local, supplier.updatedAt)) {
                    database.supplierDao().upsert(supplier)
                }
            }
            "PRODUCT" -> {
                val product = json.decodeFromJsonElement<ProductPayload>(change.payload).toEntity()
                val local = database.productDao().updatedAt(product.id)
                if (!keepsLocalEdit(OutboxEntityType.PRODUCT, product.id, local, product.updatedAt)) {
                    database.productDao().upsert(product)
                }
            }
            "COUNT" -> {
                val count = json.decodeFromJsonElement<CountPayload>(change.payload)
                database.countDao().insertIfAbsent(count.toEntity(), count.items.map { it.toEntity(count.id) })
            }
            // Before their count, when the page has them first: no foreign key (AppDatabase).
            "COUNT_EDIT" ->
                database.countDao().insertEditIfAbsent(json.decodeFromJsonElement<CountEditPayload>(change.payload).toEntity())
            "ORDER" -> {
                val order = json.decodeFromJsonElement<OrderPayload>(change.payload)
                database.supplierOrderDao().insertIfAbsent(order.toEntity(), order.items.map { it.toEntity(order.id) })
            }
            "SETTINGS" -> {
                val settings = json.decodeFromJsonElement<SettingsPayload>(change.payload).toEntity()
                val local = database.restaurantSettingsDao().updatedAt()
                if (!keepsLocalEdit(OutboxEntityType.SETTINGS, settings.id, local, settings.updatedAt)) {
                    database.restaurantSettingsDao().upsert(settings)
                }
            }
            // A type added to the server later: an installed build leaves it
            // out, so the rest of the page still applies.
            else -> Unit
        }
    }

    /**
     * Whether the stored version, edited at [local], stays against the
     * server's, edited at [pulled]: when it is newer, because it is then an
     * edit still to be sent, or one the server took after this page was read
     * (the immediate and the periodic work can overlap), which a later page
     * brings. Not when it is an edit the server rejected (#60): the server's
     * version replaces it. An older edit gives way: the server answers it
     * stale (last-write-wins).
     */
    private suspend fun keepsLocalEdit(type: OutboxEntityType, id: UUID, local: Instant?, pulled: Instant): Boolean =
        local != null && local > pulled &&
            database.outboxDao().rejectedReplacements().none { it.entityType == type && it.entityId == id && it.updatedAt() == local }

    /** When the change of this entry was made, from its payload. */
    private fun OutboxEntryEntity.updatedAt(): Instant? =
        json.parseToJsonElement(payload).jsonObject["updatedAt"]?.jsonPrimitive?.content?.let(Instant::parse)

    private companion object {
        const val BAD_REQUEST = 400
    }
}

/** A line of the user directory. The app never pushes one. */
@Serializable
internal data class UserPayload(val id: String, val username: String, val active: Boolean)

private fun UserPayload.toEntity() = UserEntity(id = UUID.fromString(id), username = username, active = active)

private fun SupplierPayload.toEntity() = SupplierEntity(
    id = UUID.fromString(id),
    name = name,
    whatsapp = whatsapp,
    notes = notes,
    updatedAt = Instant.parse(updatedAt),
    deletedAt = deletedAt?.let(Instant::parse),
)

private fun CountPayload.toEntity() = StockCountEntity(
    id = UUID.fromString(id),
    authorId = UUID.fromString(authorId),
    countedAt = Instant.parse(countedAt),
    startedAt = startedAt?.let(Instant::parse),
)

private fun CountEditPayload.toEntity() = StockCountEditEntity(
    id = UUID.fromString(id),
    stockCountId = UUID.fromString(countId),
    productId = UUID.fromString(productId),
    authorId = UUID.fromString(authorId),
    oldQuantity = oldQuantity,
    newQuantity = newQuantity,
    editedAt = Instant.parse(editedAt),
)

private fun OrderPayload.toEntity() = SupplierOrderEntity(
    id = UUID.fromString(id),
    stockCountId = UUID.fromString(countId),
    supplierId = UUID.fromString(supplierId),
    authorId = UUID.fromString(authorId),
    orderedAt = Instant.parse(orderedAt),
    message = message,
)

private fun OrderItemPayload.toEntity(orderId: String) = SupplierOrderItemEntity(
    supplierOrderId = UUID.fromString(orderId),
    productId = UUID.fromString(productId),
    packages = packages,
    packageType = packageType,
    unitsPerPackage = unitsPerPackage,
)

private fun SettingsPayload.toEntity() =
    RestaurantSettingsEntity(orderHeader = orderHeader, updatedAt = Instant.parse(updatedAt), id = UUID.fromString(id))

private fun CountItemPayload.toEntity(countId: String) = StockCountItemEntity(
    id = UUID.fromString(id),
    stockCountId = UUID.fromString(countId),
    productId = UUID.fromString(productId),
    quantity = quantity,
    note = note,
)

private fun ProductPayload.toEntity() = ProductEntity(
    id = UUID.fromString(id),
    supplierId = UUID.fromString(supplierId),
    name = name,
    description = description,
    packageType = packageType ?: PackageType.defaultFor(unitsPerPackage),
    unitsPerPackage = unitsPerPackage,
    updatedAt = Instant.parse(updatedAt),
    deletedAt = deletedAt?.let(Instant::parse),
)
