package app.beverageinventory.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.beverageinventory.domain.PackageType
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executor

/** Invented rows for the tests of the local database. Ids are random unless a test names them. */

val EDITED_AT: Instant = Instant.parse("2026-03-14T12:00:00Z")

/** [queries] runs the queries and the transactions, or the threads of Room when it is null. */
fun inMemoryDatabase(queries: Executor? = null): AppDatabase = Room.inMemoryDatabaseBuilder(
    ApplicationProvider.getApplicationContext<Context>(),
    AppDatabase::class.java,
).apply { if (queries != null) setQueryExecutor(queries) }.build()

fun aSupplier(
    name: String = "Distribuidora Aurora",
    id: UUID = UUID.randomUUID(),
    updatedAt: Instant = EDITED_AT,
    deletedAt: Instant? = null,
) = SupplierEntity(
    id = id,
    name = name,
    whatsapp = "5500900000000",
    notes = "Entrega às terças",
    updatedAt = updatedAt,
    deletedAt = deletedAt,
)

fun aProduct(
    supplierId: UUID,
    name: String = "Suco de uva",
    id: UUID = UUID.randomUUID(),
    deletedAt: Instant? = null,
) = ProductEntity(
    id = id,
    supplierId = supplierId,
    name = name,
    description = "Garrafa de 1 litro",
    packageType = PackageType.BUNDLE,
    unitsPerPackage = 6,
    updatedAt = EDITED_AT,
    deletedAt = deletedAt,
)

fun aCount(
    countedAt: Instant = EDITED_AT,
    id: UUID = UUID.randomUUID(),
    authorId: UUID = UUID.randomUUID(),
) = StockCountEntity(id = id, authorId = authorId, countedAt = countedAt)

fun anItem(
    countId: UUID,
    productId: UUID = UUID.randomUUID(),
    quantity: Int = 7,
    note: String? = null,
    id: UUID = UUID.randomUUID(),
) = StockCountItemEntity(id = id, stockCountId = countId, productId = productId, quantity = quantity, note = note)

fun anEdit(
    countId: UUID,
    productId: UUID,
    newQuantity: Int = 12,
    oldQuantity: Int? = 7,
    editedAt: Instant = EDITED_AT.plusSeconds(60),
    authorId: UUID = UUID.randomUUID(),
    id: UUID = UUID.randomUUID(),
) = StockCountEditEntity(id, countId, productId, authorId, oldQuantity, newQuantity, editedAt)

fun anOrder(
    countId: UUID,
    supplierId: UUID = UUID.randomUUID(),
    authorId: UUID = UUID.randomUUID(),
    orderedAt: Instant = EDITED_AT.plusSeconds(60),
    id: UUID = UUID.randomUUID(),
) = SupplierOrderEntity(id, countId, supplierId, authorId, orderedAt, message = "Olá!\n• Suco de uva: 2 fardos (12 un)\nObrigado!")

fun anOrderItem(orderId: UUID, productId: UUID = UUID.randomUUID(), packages: Int = 2) =
    SupplierOrderItemEntity(orderId, productId, packages, PackageType.BUNDLE, unitsPerPackage = 6)

fun anOutboxEntry(
    entityId: UUID = UUID.randomUUID(),
    createdAt: Instant = EDITED_AT,
) = OutboxEntryEntity(
    entityType = OutboxEntityType.SUPPLIER,
    entityId = entityId,
    payload = "{}",
    authorId = UUID.randomUUID(),
    createdAt = createdAt,
)
