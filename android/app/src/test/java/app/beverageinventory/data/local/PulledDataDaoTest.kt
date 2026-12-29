package app.beverageinventory.data.local

import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertFailure
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasMessage
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith

/** What only a pull writes, on an in-memory Room database: the user directory and the cursor. */
@RunWith(AndroidJUnit4::class)
class PulledDataDaoTest {

    private val database = inMemoryDatabase()
    private val users = database.userDao()
    private val cursor = database.syncCursorDao()

    @After
    fun closeDatabase() = database.close()

    /** Inactive users stay in the directory: their old counts still show who counted. */
    @Test
    fun observersSeeTheDirectorySortedWithInactiveUsers() = runTest {
        val bruno = UserEntity(id = UUID.randomUUID(), username = "bruno", active = true)
        val erica = UserEntity(id = UUID.randomUUID(), username = "érica", active = true)
        val fabio = UserEntity(id = UUID.randomUUID(), username = "fábio", active = true)

        users.observeAll().test {
            assertThat(awaitItem()).isEmpty()

            users.upsert(fabio)
            assertThat(awaitItem()).containsExactly(fabio)
            users.upsert(erica)
            assertThat(awaitItem()).containsExactly(erica, fabio)
            users.upsert(bruno)
            assertThat(awaitItem()).containsExactly(bruno, erica, fabio)

            users.upsert(erica.copy(active = false))
            assertThat(awaitItem()).containsExactly(bruno, erica.copy(active = false), fabio)
        }
    }

    @Test
    fun thereIsNoCursorBeforeTheFirstPull() = runTest {
        assertThat(cursor.current()).isNull()
    }

    @Test
    fun aNewCursorReplacesTheLastOne() = runTest {
        cursor.save(SyncCursorEntity("page-1"))
        cursor.save(SyncCursorEntity("page-2"))

        assertThat(cursor.current()).isEqualTo("page-2")
    }

    @Test
    fun aPageThatFailsKeepsTheCursorOfThePageBefore() = runTest {
        cursor.save(SyncCursorEntity("page-1"))

        assertFailure {
            database.withTransaction {
                database.supplierDao().upsert(aSupplier())
                cursor.save(SyncCursorEntity("page-2"))
                error("the page is broken")
            }
        }.hasMessage("the page is broken")

        assertThat(cursor.current()).isEqualTo("page-1")
        assertThat(database.supplierDao().observeAll().first()).isEmpty()
    }
}
