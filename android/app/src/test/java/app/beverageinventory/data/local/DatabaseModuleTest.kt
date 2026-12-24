package app.beverageinventory.data.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEqualTo
import assertk.assertions.isSameInstanceAs
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.util.UUID
import javax.inject.Inject
import javax.inject.Provider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The database of the app, as the Hilt graph builds it: one instance, on a file. */
@HiltAndroidTest
@Config(application = HiltTestApplication::class)
@RunWith(AndroidJUnit4::class)
class DatabaseModuleTest {

    @get:Rule
    val hilt = HiltAndroidRule(this)

    @Inject
    lateinit var database: AppDatabase

    @Inject
    lateinit var databaseAgain: Provider<AppDatabase>

    @Inject
    lateinit var catalog: CatalogRepository

    @Inject
    lateinit var counts: CountRepository

    @Before
    fun inject() = hilt.inject()

    @After
    fun closeDatabase() = database.close()

    /** Two instances would not see each other's writes: a screen would miss the changes. */
    @Test
    fun theWholeAppSharesOneDatabase() = runTest {
        val supplier = aSupplier()
        val count = aCount()
        assertThat(databaseAgain.get()).isSameInstanceAs(database)

        catalog.saveSupplier(supplier, authorId = UUID.randomUUID())
        counts.saveCount(count, listOf(anItem(count.id)))

        assertThat(database.outboxDao().observeAll().first().map { it.entityId })
            .containsExactly(supplier.id, count.id)
    }

    /** The queue must outlive the process and a reboot (offline-sync.md). */
    @Test
    fun outboxEntriesSurviveClosingAndReopeningTheDatabase() = runTest {
        val rejected = aCount()
        val pending = aCount()
        counts.saveCount(rejected, listOf(anItem(rejected.id)))
        counts.saveCount(pending, listOf(anItem(pending.id)))
        database.outboxDao().reject(database.outboxDao().pending().first().id, "invalid")
        val before = database.outboxDao().observeAll().first()
        database.close()

        val reopened = DatabaseModule.database(ApplicationProvider.getApplicationContext<Context>())
        try {
            assertThat(reopened.outboxDao().observeAll().first()).isEqualTo(before)
            assertThat(reopened.outboxDao().pending().map { it.entityId }).containsExactly(pending.id)
        } finally {
            reopened.close()
        }
    }
}
