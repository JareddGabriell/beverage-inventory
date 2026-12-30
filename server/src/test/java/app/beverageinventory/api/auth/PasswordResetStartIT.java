package app.beverageinventory.api.auth;

import static app.beverageinventory.api.auth.PasswordResetRequests.awaitCode;
import static app.beverageinventory.api.auth.PasswordResetRequests.uniqueEmail;
import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Locale;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /auth/password-reset (#51): an email address. The response is the same
 * 204 whether or not the address is of an active account, so it does not tell
 * which addresses are; only those get a code, the manager's and the staff's
 * alike (#137). At most 5 starts per address in 15 minutes send an email
 * (decided on #51, 2026-12-23).
 */
@QuarkusTest
class PasswordResetStartIT {

    private static final int MAX_STARTS = 5;
    private static final Duration START_WINDOW = Duration.ofMinutes(15);

    @Inject
    MockMailbox mailbox;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    @Inject
    TestClock clock;

    private TestUsers users;
    private String managerEmail;

    @BeforeEach
    void open() throws SQLException {
        users = new TestUsers(dataSource, hashes);
        managerEmail = uniqueEmail("gerente");
        users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true, managerEmail);
        mailbox.clear();
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        users.close();
    }

    @Test
    void theManagersAddressGetsACode() {
        Response response = PasswordResetRequests.start(managerEmail);

        response.then().statusCode(204);
        assertThat(response.asString()).isEmpty();
        String code = awaitCode(mailbox, managerEmail, 1);
        assertThat(code).hasSize(6);
    }

    @Test
    void theAddressIsMatchedWhateverItsCase() {
        PasswordResetRequests.start(managerEmail.toUpperCase(Locale.ROOT)).then().statusCode(204);

        awaitCode(mailbox, managerEmail, 1);
    }

    @Test
    void anUnknownAddressGetsTheSameResponseAndNothingIsSent() {
        String unknown = uniqueEmail("ninguem");

        Response response = PasswordResetRequests.start(unknown);

        response.then().statusCode(204);
        assertThat(response.asString()).isEmpty();
        assertNothingSentBeforeTheNextStart();
    }

    @Test
    void aStaffAddressGetsACodeToo() throws SQLException {
        String staff = uniqueEmail("equipe");
        users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true, staff);

        Response response = PasswordResetRequests.start(staff);

        response.then().statusCode(204);
        assertThat(response.asString()).isEmpty();
        awaitCode(mailbox, staff, 1);
    }

    @Test
    void theAddressOfAnInactiveAccountGetsTheSameResponseAndNothingIsSent() throws SQLException {
        String inactive = uniqueEmail("inativo");
        users.create(TestUsers.uniqueUsername("inativo"), TestUsers.randomPassword(), "staff", false, inactive);

        Response response = PasswordResetRequests.start(inactive);

        response.then().statusCode(204);
        assertThat(response.asString()).isEmpty();
        assertNothingSentBeforeTheNextStart();
    }

    @Test
    void theSixthStartWithinFifteenMinutesSendsNothing() {
        for (int i = 1; i <= MAX_STARTS; i++) {
            PasswordResetRequests.start(managerEmail).then().statusCode(204);
            awaitCode(mailbox, managerEmail, i);
        }

        PasswordResetRequests.start(managerEmail).then().statusCode(204);
        clock.advance(START_WINDOW);
        PasswordResetRequests.start(managerEmail).then().statusCode(204);

        // The 7th start, after the window, sends the 6th email: the 6th start sent none.
        awaitCode(mailbox, managerEmail, MAX_STARTS + 1);
    }

    @Test
    void anAddressThatIsNotAnEmailIsAnInvalidField() {
        JsonPath problem = assertProblem(PasswordResetRequests.start("not-an-email"), 400, "Bad Request",
                PasswordResetRequests.START);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("email");
    }

    /**
     * Starts a reset for the manager and waits for its email. The starts run
     * in order, so once it arrives every earlier start has finished: if it is
     * the only email, they sent nothing.
     */
    private void assertNothingSentBeforeTheNextStart() {
        PasswordResetRequests.start(managerEmail).then().statusCode(204);
        awaitCode(mailbox, managerEmail, 1);
        assertThat(mailbox.getTotalMessagesSent()).as("emails sent in this test").isEqualTo(1);
    }
}
