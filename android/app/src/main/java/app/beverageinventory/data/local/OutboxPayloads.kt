package app.beverageinventory.data.local

import app.beverageinventory.domain.PackageType
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.serialization.Serializable

// The JSON of an outbox entry: a copy of the entity when it was changed, so a
// later change does not alter what an earlier entry sends. These classes are
// apart from the Room entities because a column can be renamed with a
// Migration, and the entries already queued on the phones cannot.
// LANDMINE: from the first build installed on a phone, a renamed or removed
// field breaks the entries queued by the older build (offline-sync.md).

@Serializable
internal data class SupplierPayload(
    val id: String,
    val name: String,
    val whatsapp: String?,
    val notes: String?,
    val updatedAt: String,
    val deletedAt: String?,
)

@Serializable
internal data class ProductPayload(
    val id: String,
    val supplierId: String,
    val name: String,
    val description: String?,
    /** Null only in an entry queued before the types (#118): the server then goes by the units. */
    val packageType: PackageType? = null,
    val unitsPerPackage: Int,
    val minStock: Int? = null,
    val targetStock: Int? = null,
    val updatedAt: String,
    val deletedAt: String?,
)

/** An entry queued before #118 also has a supplierId, which is ignored here and by the server. */
@Serializable
internal data class CountPayload(
    val id: String,
    val authorId: String,
    val countedAt: String,
    val items: List<CountItemPayload>,
)

@Serializable
internal data class CountItemPayload(
    val id: String,
    val productId: String,
    val quantity: Int,
    val note: String?,
)

internal fun SupplierEntity.toPayload() = SupplierPayload(
    id = id.toString(),
    name = name,
    whatsapp = whatsapp,
    notes = notes,
    updatedAt = updatedAt.toPayload(),
    deletedAt = deletedAt?.toPayload(),
)

internal fun ProductEntity.toPayload() = ProductPayload(
    id = id.toString(),
    supplierId = supplierId.toString(),
    name = name,
    description = description,
    packageType = packageType,
    unitsPerPackage = unitsPerPackage,
    minStock = minStock,
    targetStock = targetStock,
    updatedAt = updatedAt.toPayload(),
    deletedAt = deletedAt?.toPayload(),
)

internal fun StockCountEntity.toPayload(items: List<StockCountItemEntity>) = CountPayload(
    id = id.toString(),
    authorId = authorId.toString(),
    countedAt = countedAt.toPayload(),
    items = items.map {
        CountItemPayload(
            id = it.id.toString(),
            productId = it.productId.toString(),
            quantity = it.quantity,
            note = it.note,
        )
    },
)

/**
 * ISO-8601 in UTC, in milliseconds as InstantConverter stores it. Otherwise
 * the server would get a later updated_at than the one in the row, and
 * last-write-wins would take this device's own edit for a newer one.
 */
private fun Instant.toPayload(): String = truncatedTo(ChronoUnit.MILLIS).toString()
