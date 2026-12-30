package app.beverageinventory.supplier

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CountDraftRepository
import app.beverageinventory.data.local.CountRepository
import app.beverageinventory.data.local.OrderRepository
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.network.NetworkModule
import java.time.Clock
import org.junit.rules.ExternalResource

/** The real catalog and counts on an in-memory database, closed after the test. */
class CatalogOnThisPhone(clock: Clock) : ExternalResource() {
    val database: AppDatabase = inMemoryDatabase()
    val catalog = CatalogRepository(database, OutboxWriter(database, clock), NetworkModule.json())
    val counts = CountRepository(database, OutboxWriter(database, clock), NetworkModule.json())
    val drafts = CountDraftRepository(database, counts, clock)
    val orders = OrderRepository(database, OutboxWriter(database, clock), NetworkModule.json())

    override fun after() = database.close()
}
