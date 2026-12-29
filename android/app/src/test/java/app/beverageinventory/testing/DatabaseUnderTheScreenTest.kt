package app.beverageinventory.testing

import androidx.activity.ComponentActivity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.messageContains
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/** The end of a test that runs MainActivity (#129): a query that finds the database closed would fail another test. */
@RunWith(AndroidJUnit4::class)
class DatabaseUnderTheScreenTest {

    /** What no one catches, which kotlinx-coroutines-test would report in the next runTest. */
    private val uncaught = CopyOnWriteArrayList<Throwable>()

    /** Stands for the ViewModels of a screen. */
    private val screen = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> uncaught += e })

    /** Cancelling a screen does not stop a query that already has a thread. One that still waits for it never runs. */
    @Test
    fun aQueryRunningWhenTheScreenClosesEndsBeforeTheDatabaseCloses() {
        val rule = DatabaseUnderTheScreen()
        val database = rule.database
        val running = CountDownLatch(1)

        rule.around {
            val connection = database.openHelper.writableDatabase
            screen.launch(database.queryExecutor.asCoroutineDispatcher()) {
                running.countDown()
                // Goes on only once the end of the test has begun.
                while (database.isOpen && !rule.isEnding()) Thread.onSpinWait()
                connection.query("SELECT * FROM sync_cursor").close()
            }
            running.await()
            screen.cancel()
        }
        runBlocking { screen.coroutineContext.job.join() }

        assertThat(uncaught).isEmpty()
        assertThat(database.isOpen).isFalse()
    }

    @Test
    fun aQueryThatNeverEndsFailsTheTestInsteadOfHangingTheBuild() {
        val rule = DatabaseUnderTheScreen(timeout = 100.milliseconds)
        val stuck = CountDownLatch(1)

        val failure = runCatching { rule.around { rule.database.queryExecutor.execute { stuck.await() } } }.exceptionOrNull()
        stuck.countDown()

        assertThat(failure).isNotNull().messageContains("still running")
    }

    /** The order of the rules is easy to get wrong, and the failure it causes shows up in another test. */
    @Test
    fun aScreenThatIsStillOpenFailsTheTest() {
        val rule = DatabaseUnderTheScreen()
        val open = ActivityScenario.launch(ComponentActivity::class.java)

        val failure = runCatching { rule.around {} }.exceptionOrNull()
        open.close()

        assertThat(failure).isNotNull().messageContains("lower order")
    }

    private fun DatabaseUnderTheScreen.isEnding() = (database.queryExecutor as? ExecutorService)?.isShutdown == true

    private fun DatabaseUnderTheScreen.around(test: () -> Unit) = apply(
        object : Statement() {
            override fun evaluate() = test()
        },
        Description.EMPTY,
    ).evaluate()
}
