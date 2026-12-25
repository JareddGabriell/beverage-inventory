package app.beverageinventory.supplier

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.OutboxWriter
import app.beverageinventory.data.local.inMemoryDatabase
import app.beverageinventory.data.network.NetworkModule
import java.time.Clock
import org.junit.rules.ExternalResource

/** The real catalog on an in-memory database, closed after the test. */
class CatalogOnThisPhone(clock: Clock) : ExternalResource() {
    val database: AppDatabase = inMemoryDatabase()
    val catalog = CatalogRepository(database, OutboxWriter(database, clock), NetworkModule.json())

    override fun after() = database.close()
}
