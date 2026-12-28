package app.beverageinventory.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

/** The theme mode of the device, in a real DataStore file (#69). */
@RunWith(AndroidJUnit4::class)
class ThemeRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun withoutAChoiceTheThemeFollowsTheSystem() = runTest {
        assertThat(ThemeRepository(store(backgroundScope)).mode.first()).isEqualTo(ThemeMode.System)
    }

    @Test
    fun aChoiceShowsAtOnce() = runTest {
        val repository = ThemeRepository(store(backgroundScope))

        repository.mode.test {
            assertThat(awaitItem()).isEqualTo(ThemeMode.System)
            repository.setMode(ThemeMode.Dark)
            assertThat(awaitItem()).isEqualTo(ThemeMode.Dark)
            repository.setMode(ThemeMode.System)
            assertThat(awaitItem()).isEqualTo(ThemeMode.System)
        }
    }

    @Test
    fun everyModeIsStillThereAfterARestart() = runTest {
        for (mode in ThemeMode.entries) {
            beforeARestart { ThemeRepository(it).setMode(mode) }

            var afterTheRestart: ThemeMode? = null
            beforeARestart { afterTheRestart = ThemeRepository(it).mode.first() }

            assertThat(afterTheRestart).isEqualTo(mode)
        }
    }

    /** Written by a newer version of the app, before a downgrade. */
    @Test
    fun aModeThisBuildDoesNotKnowFollowsTheSystem() = runTest {
        val store = store(backgroundScope)
        store.edit { it[stringPreferencesKey("theme_mode")] = "sepia" }

        assertThat(ThemeRepository(store).mode.first()).isEqualTo(ThemeMode.System)
    }

    /** The watch of the theme lives as long as the process, which also sends the counts: it must not fail. */
    @Test
    fun aFailedReadFollowsTheSystemAndReadsAgain() = runTest {
        val store = store(backgroundScope)
        ThemeRepository(store).setMode(ThemeMode.Dark)

        ThemeRepository(FailingOnce(store)).mode.test {
            assertThat(awaitItem()).isEqualTo(ThemeMode.System)
            assertThat(awaitItem()).isEqualTo(ThemeMode.Dark)
        }
    }

    /** A full disk, for example. The old mode stays, on the screen too. */
    @Test
    fun aFailedWriteKeepsTheOldMode() = runTest {
        val repository = ThemeRepository(FailingOnce(store(backgroundScope)))

        val result = runCatching { repository.setMode(ThemeMode.Dark) }

        assertThat(result.exceptionOrNull()).isNull()
        assertThat(repository.mode.first()).isEqualTo(ThemeMode.System)
    }

    /** Its first read fails, and every write. */
    private class FailingOnce(private val store: DataStore<Preferences>) : DataStore<Preferences> {
        private var failed = false

        override val data: Flow<Preferences> = flow {
            if (!failed) {
                failed = true
                throw IOException("read")
            }
            emitAll(store.data)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            throw IOException("write")
    }

    /** Runs [use] on a store that stops afterwards, as when the process ends. */
    private suspend fun TestScope.beforeARestart(use: suspend (DataStore<Preferences>) -> Unit) {
        val process = Job()
        use(store(CoroutineScope(backgroundScope.coroutineContext + process)))
        process.cancelAndJoin()
    }

    private fun store(scope: CoroutineScope): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { folder.root.resolve("settings.preferences_pb") },
    )
}
