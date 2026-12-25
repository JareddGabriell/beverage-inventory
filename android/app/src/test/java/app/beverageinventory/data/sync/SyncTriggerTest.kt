package app.beverageinventory.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import app.beverageinventory.data.session.SessionFakes
import assertk.assertThat
import assertk.assertions.isEqualTo
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** When the app asks WorkManager to sync. WorkManager is a mock that counts the requests. */
@RunWith(AndroidJUnit4::class)
class SyncTriggerTest {

    @get:Rule
    val phone = SyncPhone()

    private val syncs = MutableStateFlow(0)
    private val periodicSyncs = MutableStateFlow(0)
    private val workManager = mockk<WorkManager>()
    private var watching: Job? = null

    @Before
    fun countRequests() {
        every {
            workManager.enqueueUniqueWork(SyncScheduler.NOW, ExistingWorkPolicy.REPLACE, any<OneTimeWorkRequest>())
        } answers {
            syncs.update { it + 1 }
            mockk()
        }
        every {
            workManager.enqueueUniquePeriodicWork(
                SyncScheduler.PERIODIC,
                ExistingPeriodicWorkPolicy.UPDATE,
                any<PeriodicWorkRequest>(),
            )
        } answers {
            periodicSyncs.update { it + 1 }
            mockk()
        }
    }

    /**
     * Waits for the trigger to stop before the rule closes the database. A
     * cancel alone returns while the trigger may still be between two
     * suspensions on its IO thread, about to open a query: it would then throw
     * on the closed database, and runTest would fail the next test with it.
     */
    @After
    fun stopWatching() {
        runBlocking { watching?.cancelAndJoin() }
    }

    @Test
    fun everyNewChangeAsksForASync() = runTest {
        phone.signIn()
        watch()

        phone.count()
        assertAsked(syncs, 1)
        phone.count()
        assertAsked(syncs, 2)
    }

    /** Counts made offline, or before the app was closed. */
    @Test
    fun theQueueLeftFromBeforeIsSentWhenTheAppOpens() = runTest {
        phone.signIn()
        phone.count()

        watch()

        assertAsked(syncs, 1)
    }

    @Test
    fun theNextUserSendsTheQueueOfTheOneBefore() = runTest {
        phone.signIn()
        phone.count()
        watch()
        assertAsked(syncs, 1)

        phone.sessions.signOut()
        phone.signIn()

        assertAsked(syncs, 2)
    }

    @Test
    fun aPeriodicSyncStartsWithTheSessionAndWithoutAnythingToSend() = runTest {
        watch()
        assertThat(periodicSyncs.value).isEqualTo(0)

        phone.signIn()

        assertAsked(periodicSyncs, 1)
        assertThat(syncs.value).isEqualTo(0)
    }

    /** A sync replaces the one that is running, so an acknowledgement or new tokens must not ask for one. */
    @Test
    fun anAcknowledgementOrARefreshAsksForNothing() = runTest {
        val user = UUID.randomUUID()
        phone.signIn(user)
        repeat(2) { phone.count() }
        watch()
        assertAsked(syncs, 1)

        phone.database.outboxDao().delete(phone.database.outboxDao().pending().last().id)
        phone.sessions.store(SessionFakes.tokenResponse(userId = user.toString()))

        // Holds for a whole second: a request that should not come would come late.
        verify(timeout = 1_000, exactly = 1) {
            workManager.enqueueUniqueWork(any(), any(), any<OneTimeWorkRequest>())
        }
        phone.count()
        assertAsked(syncs, 2)
    }

    private fun watch() {
        val scheduler = SyncScheduler { workManager }
        watching = SyncTrigger(phone.sessions, phone.database, scheduler, Dispatchers.IO).start()
    }

    /** Room and DataStore answer on their own threads, so the request comes a moment later. */
    private suspend fun assertAsked(requests: MutableStateFlow<Int>, times: Int) {
        withContext(Dispatchers.IO) { withTimeoutOrNull(5_000) { requests.first { it >= times } } }
        assertThat(requests.value).isEqualTo(times)
    }
}
