package app.beverageinventory.account

import app.beverageinventory.data.session.AccountRepository
import app.beverageinventory.data.session.FakeAuthApi
import app.beverageinventory.data.session.SessionFakes
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.testing.MainDispatcherRule
import kotlinx.coroutines.test.TestScope
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/** What the ViewModel tests of the account screens share: a fake server and a real DataStore file (fake cipher). */
abstract class AccountTestBase {

    @get:Rule
    val main = MainDispatcherRule()

    @get:Rule
    val folder = TemporaryFolder()

    protected val api = FakeAuthApi()
    protected val password = SessionFakes.secret()

    protected fun TestScope.sessions() =
        SessionRepository(api, SessionFakes.store(folder.newFolder().resolve("session.pb"), backgroundScope), SessionFakes.clock)

    protected fun TestScope.accounts() = AccountRepository(api, sessions())
}
