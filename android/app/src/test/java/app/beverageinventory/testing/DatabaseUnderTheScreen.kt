package app.beverageinventory.testing

import android.app.Activity
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.inMemoryDatabase
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import org.junit.rules.ExternalResource

/**
 * The in-memory database of a test that runs the real MainActivity. Give it
 * a lower order than the Compose rule, so the activity is gone when it closes.
 *
 * LANDMINE: never close this database in an @After. JUnit runs it while the
 * activity is still open, and a query of a screen then finds the database
 * closed. No test catches that, so kotlinx-coroutines-test reports it in the
 * next runTest, often in another class (#129).
 */
class DatabaseUnderTheScreen(private val timeout: Duration = 10.seconds) : ExternalResource() {
    private val queries = Executors.newFixedThreadPool(ROOM_THREADS)

    val database: AppDatabase = inMemoryDatabase(queries)

    override fun after() {
        try {
            check(openActivities().isEmpty()) { "The activity is still open: give this rule a lower order than the Compose rule" }
            // The end of the activity cancels its coroutines, but not a query that already runs.
            queries.shutdown()
            check(queries.awaitTermination(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
                "A query is still running $timeout after the end of the activity"
            }
        } finally {
            queries.shutdownNow()
            database.close()
        }
    }

    private fun openActivities(): List<Activity> {
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        return (Stage.entries - Stage.DESTROYED).flatMap { monitor.getActivitiesInStage(it) }
    }

    private companion object {
        /** As many as Room uses by default. */
        const val ROOM_THREADS = 4
    }
}
