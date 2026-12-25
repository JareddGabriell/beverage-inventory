package app.beverageinventory.data.sync

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.local.SyncCursorEntity
import app.beverageinventory.data.local.aSupplier
import app.beverageinventory.data.session.FakeAuthServer
import app.beverageinventory.data.session.SessionFakes
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.time.Duration
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Whether the pull is stuck (#62): a run that cannot get past a page says so
 * in Room, and a lost connection does not, so the screens can tell the two
 * apart. The pull that finishes clears it.
 */
@RunWith(AndroidJUnit4::class)
class PullStuckTest {

    @get:Rule
    val phone = SyncPhone()

    /** A supplier without its name: this build cannot read it. */
    private val unreadable = PulledChange("SUPPLIER", buildJsonObject { put("id", UUID.randomUUID().toString()) })

    @Test
    fun aPageThatCannotBeReadMarksThePullStuck() = runTest {
        phone.signIn()
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.stuckSince()).isEqualTo(SessionFakes.NOW)
    }

    @Test
    fun aLostConnectionIsNotStuck() = runTest {
        phone.signIn()
        phone.pullAnswer = { MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build() }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.stuckSince()).isNull()
    }

    @Test
    fun aServerErrorIsNotStuck() = runTest {
        phone.signIn()
        phone.pullAnswer = { FakeAuthServer.status(503) }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.stuckSince()).isNull()
    }

    @Test
    fun aPullThatFinishesClearsIt() = runTest {
        phone.signIn()
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()
        phone.pullAnswer = { page(listOf(aSupplier().pulled()), cursor = "c1") }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.Done)

        assertThat(phone.stuckSince()).isNull()
    }

    /** A page saved past the place it was stuck at: changes arrive again, even if the run then loses the connection. */
    @Test
    fun aRunThatGetsPastThePageClearsItBeforeItEnds() = runTest {
        phone.signIn()
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()
        phone.pullAnswer = { since ->
            if (since == null) {
                page(listOf(aSupplier().pulled()), cursor = "c1", hasMore = true)
            } else {
                MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
            }
        }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.stuckSince()).isNull()
    }

    /**
     * Out of order: while this run waited for its answer, another run moved
     * the cursor and finished. The refusal of the old place says nothing
     * about the new one.
     */
    @Test
    fun aRefusalForACursorAnotherRunMovedMeanwhileIsNotStuck() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("c1"))
        phone.onPull = { since ->
            if (since == "c1") runBlocking { phone.database.syncCursorDao().save(SyncCursorEntity("c2")) }
        }
        phone.pullAnswer = { versionRefused() }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.stuckSince()).isNull()
    }

    /** The runs that follow keep the time it got stuck; a lost connection in between changes nothing. */
    @Test
    fun itStaysStuckSinceTheFirstRunUntilAPullFinishes() = runTest {
        phone.signIn()
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }
        phone.puller.pull()
        phone.clock.advance(Duration.ofMinutes(15))
        phone.pullAnswer = { MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build() }
        phone.puller.pull()
        phone.clock.advance(Duration.ofMinutes(15))
        phone.pullAnswer = { page(listOf(unreadable), cursor = "c1") }

        phone.puller.pull()

        assertThat(phone.stuckSince()).isEqualTo(SessionFakes.NOW)
    }

    @Test
    fun aServerThatGivesBackTheSameCursorWithMoreToComeIsStuck() = runTest {
        phone.signIn()
        phone.pullAnswer = { page(emptyList(), cursor = "c1", hasMore = true) }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.pulls).isEqualTo(listOf(null, "c1"))
        assertThat(phone.stuckSince()).isEqualTo(SessionFakes.NOW)
    }

    /** The version of a build the server no longer takes: every run gets the same answer. */
    @Test
    fun aRefusalOfTheRequestIsStuck() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("c1"))
        phone.pullAnswer = { versionRefused() }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.TryAgain)

        assertThat(phone.stuckSince()).isEqualTo(SessionFakes.NOW)
    }

    @Test
    fun aRefusedCursorIsNotStuck() = runTest {
        phone.signIn()
        phone.database.syncCursorDao().save(SyncCursorEntity("from-another-server"))
        phone.pullAnswer = { since ->
            if (since == null) page(emptyList(), cursor = "c1") else versionRefused(namesAField = false)
        }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.Done)

        assertThat(phone.stuckSince()).isNull()
    }

    /**
     * Out of order: another run moved the cursor while this page was on its
     * way. The page is dropped unread, and this run goes on from there.
     */
    @Test
    fun anUnreadablePageDroppedForACursorAnotherRunMovedIsNotStuck() = runTest {
        phone.signIn()
        phone.onPull = { since ->
            if (since == null) runBlocking { phone.database.syncCursorDao().save(SyncCursorEntity("c5")) }
        }
        phone.pullAnswer = { since ->
            if (since == null) page(listOf(unreadable), cursor = "c1") else page(emptyList(), cursor = "c6")
        }

        assertThat(phone.puller.pull()).isEqualTo(PullResult.Done)

        assertThat(phone.stuckSince()).isNull()
    }

    /** A 400 problem; with [namesAField] false it is the one of a cursor the server did not issue. */
    private fun versionRefused(namesAField: Boolean = true): MockResponse {
        val errors = if (namesAField) ""","errors":[{"field":"pull.version","message":"must match \"v1\""}]""" else ""
        return MockResponse.Builder()
            .code(400)
            .addHeader("Content-Type", "application/problem+json")
            .body("""{"type":"about:blank","title":"Bad Request","status":400$errors}""")
            .build()
    }
}
