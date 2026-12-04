package app.beverageinventory.probe

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Integration layer: Room on an in-memory database (Robolectric), observed with
 * Turbine inside runTest. Screens observe Room the same way (offline-sync.md).
 */
@RunWith(AndroidJUnit4::class)
class ProbeDatabaseTest {

    private lateinit var database: ProbeDatabase

    @Before
    fun openDatabase() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            ProbeDatabase::class.java,
        ).build()
    }

    @After
    fun closeDatabase() {
        database.close()
    }

    @Test
    fun observersSeeEveryInsert() = runTest {
        val dao = database.probeDao()
        val water = ProbeEntity(id = "6f1c2a4e-1d0b-4b7e-9a35-2f8e7c1d9b01", name = "Agua")
        val juice = ProbeEntity(id = "b2d4e6f8-3a5c-4e7a-8c9e-1f3b5d7a9c02", name = "Suco")

        dao.observeAll().test {
            assertThat(awaitItem()).isEmpty()

            dao.insert(juice)
            assertThat(awaitItem()).containsExactly(juice)

            dao.insert(water)
            assertThat(awaitItem()).containsExactly(water, juice)
        }
    }
}
