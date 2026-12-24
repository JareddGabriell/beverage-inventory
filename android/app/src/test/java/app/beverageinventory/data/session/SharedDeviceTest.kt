package app.beverageinventory.data.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.beverageinventory.data.sync.SyncPhone
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A phone that several people use: the queue of one user stays through the
 * sign-out and goes out with the session of the next. Everything on the phone
 * is real; the server is a MockWebServer (SyncPhone).
 */
@RunWith(AndroidJUnit4::class)
class SharedDeviceTest {

    @get:Rule
    val phone = SyncPhone()

    private val ana = UUID.randomUUID()
    private val bruno = UUID.randomUUID()

    @Test
    fun theQueueSurvivesTheSignOutWithItsAuthor() = runTest {
        phone.signIn(ana)
        repeat(2) { phone.count(ana) }
        val queued = phone.queue()

        phone.sessions.signOut()

        assertThat(phone.sessions.session.first()).isNull()
        assertThat(phone.queue()).isEqualTo(queued)
        assertThat(queued.map { it.authorId }).containsExactly(ana, ana)
    }

    @Test
    fun theNextUserSendsTheQueueAndEachCountKeepsItsAuthor() = runTest {
        phone.signIn(ana)
        phone.count(ana)
        phone.sessions.signOut()
        val brunos = phone.signIn(bruno)
        phone.count(bruno)

        phone.sender.send()

        assertSentWith(brunos.accessToken, ana, bruno)
    }

    @Test
    fun theSameUserSendsTheQueueAfterSigningInAgain() = runTest {
        val before = phone.signIn(ana)
        phone.count(ana)
        phone.sessions.signOut()
        val after = phone.signIn(ana)

        phone.sender.send()

        assertThat(after.accessToken == before.accessToken).isEqualTo(false)
        assertSentWith(after.accessToken, ana)
    }

    private suspend fun assertSentWith(accessToken: String, vararg authors: UUID) {
        val authorOfEach = phone.pushes.flatMap { it.items }.map { it.payload.getValue("authorId").jsonPrimitive.content }
        assertThat(authorOfEach).containsExactly(*authors.map { it.toString() }.toTypedArray())
        assertThat(phone.auth.requests.map { it.headers["Authorization"] }).containsExactly("Bearer $accessToken")
        assertThat(phone.queue()).isEmpty()
    }
}
