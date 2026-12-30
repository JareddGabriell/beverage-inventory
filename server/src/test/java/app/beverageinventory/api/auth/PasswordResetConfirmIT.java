package app.beverageinventory.api.auth;

import static app.beverageinventory.api.auth.PasswordResetRequests.awaitCode;
import static app.beverageinventory.api.auth.PasswordResetRequests.otherThan;
import static app.beverageinventory.api.auth.PasswordResetRequests.uniqueEmail;
import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.mailer.MockMailbox;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.smallrye.jwt.auth.principal.JWTParser;
import io.smallrye.jwt.auth.principal.ParseException;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /auth/password-reset/confirm (#51): the email, the 6-digit code sent
 * to it and the new password. A success sets the password, revokes every
 * refresh token family of the manager and returns a new session. The code is
 * valid for 15 minutes and works once, and the 5th wrong code invalidates it.
 * Every refusal is the same 400, so it does not tell whether the address is
 * the manager's (decided on #51, 2026-12-23).
 */
@QuarkusTest
class PasswordResetConfirmIT {

    private static final Duration CODE_VALIDITY = Duration.ofMinutes(15);
    private static final int MAX_CODE_ATTEMPTS = 5;
    private static final String REFUSED =
            "The email or the code is not valid, or the code expired or was used. Request a new code.";

    @Inject
    MockMailbox mailbox;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    @Inject
    TestClock clock;

    @Inject
    JWTParser parser;

    private TestUsers users;
    private UUID managerId;
    private String username;
    private String oldPassword;
    private String email;
    private int emailsSent;

    @BeforeEach
    void open() throws SQLException {
        users = new TestUsers(dataSource, hashes);
        username = TestUsers.uniqueUsername("gerente");
        oldPassword = TestUsers.randomPassword();
        email = uniqueEmail("gerente");
        managerId = users.create(username, oldPassword, "manager", true, email);
        mailbox.clear();
        emailsSent = 0;
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        users.close();
    }

    @Test
    void theRightCodeSetsTheNewPasswordAndReturnsASession() throws ParseException {
        String code = startAndReadCode();
        String newPassword = TestUsers.randomPassword();

        Response response = PasswordResetRequests.confirm(email, code, newPassword);

        response.then().statusCode(200).contentType(ContentType.JSON);
        JsonPath body = response.jsonPath();
        assertThat(body.getString("tokenType")).isEqualTo("Bearer");
        JsonWebToken token = parser.parse(body.getString("accessToken"));
        assertThat(token.getSubject()).isEqualTo(managerId.toString());
        assertThat(token.getGroups()).containsExactly("manager");
        assertThat(body.getMap("user")).isEqualTo(
                Map.of("id", managerId.toString(), "username", username, "role", "manager"));
        AuthRequests.refresh(body.getString("refreshToken")).then().statusCode(200);
        AuthRequests.login(username, newPassword).then().statusCode(200);
        AuthRequests.login(username, oldPassword).then().statusCode(401);
    }

    @Test
    void aResetRevokesEveryRefreshTokenFamilyOfTheManager() {
        String firstDevice = refreshTokenOfANewLogin();
        String secondDevice = refreshTokenOfANewLogin();
        String code = startAndReadCode();

        PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()).then().statusCode(200);

        AuthRequests.refresh(firstDevice).then().statusCode(401);
        AuthRequests.refresh(secondDevice).then().statusCode(401);
    }

    @Test
    void aStaffMemberSignsInWithTheirOwnRoleAndTheirOtherSessionsEnd() throws SQLException, ParseException {
        String staffUsername = TestUsers.uniqueUsername("equipe");
        String staffPassword = TestUsers.randomPassword();
        String staffEmail = uniqueEmail("equipe");
        UUID staff = users.create(staffUsername, staffPassword, "staff", true, staffEmail);
        String otherDevice = AuthRequests.login(staffUsername, staffPassword).jsonPath().getString("refreshToken");
        String managersDevice = refreshTokenOfANewLogin();
        PasswordResetRequests.start(staffEmail).then().statusCode(204);
        String newPassword = TestUsers.randomPassword();

        Response response = PasswordResetRequests.confirm(staffEmail, awaitCode(mailbox, staffEmail, 1), newPassword);

        response.then().statusCode(200);
        JsonPath body = response.jsonPath();
        assertThat(parser.parse(body.getString("accessToken")).getGroups()).containsExactly("staff");
        assertThat(body.getMap("user")).isEqualTo(
                Map.of("id", staff.toString(), "username", staffUsername, "role", "staff"));
        AuthRequests.refresh(otherDevice).then().statusCode(401);
        AuthRequests.refresh(managersDevice).then().statusCode(200);
        AuthRequests.login(staffUsername, newPassword).then().statusCode(200);
        AuthRequests.login(staffUsername, staffPassword).then().statusCode(401);
    }

    @Test
    void anAccountDeactivatedAfterTheStartIsRefusedAsAWrongCodeIs() throws SQLException {
        String staffEmail = uniqueEmail("equipe");
        UUID staff = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true,
                staffEmail);
        PasswordResetRequests.start(staffEmail).then().statusCode(204);
        String code = awaitCode(mailbox, staffEmail, 1);
        users.deactivate(staff);

        assertRefused(PasswordResetRequests.confirm(staffEmail, code, TestUsers.randomPassword()));
    }

    @Test
    void aWrongCodeIsRefusedAndTheRightOneStillWorks() {
        String code = startAndReadCode();

        assertRefused(PasswordResetRequests.confirm(email, otherThan(code), TestUsers.randomPassword()));

        AuthRequests.login(username, oldPassword).then().statusCode(200);
        PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()).then().statusCode(200);
    }

    @Test
    void anUnknownAddressIsRefusedAsAWrongCodeIs() {
        assertRefused(PasswordResetRequests.confirm(uniqueEmail("ninguem"), "123456", TestUsers.randomPassword()));
    }

    @Test
    void theManagersAddressWithoutAStartIsRefusedAsAWrongCodeIs() {
        assertRefused(PasswordResetRequests.confirm(email, "123456", TestUsers.randomPassword()));
    }

    @Test
    void anExpiredCodeIsRefused() {
        String code = startAndReadCode();
        clock.advance(CODE_VALIDITY);

        assertRefused(PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()));

        AuthRequests.login(username, oldPassword).then().statusCode(200);
    }

    @Test
    void aUsedCodeIsRefused() {
        String code = startAndReadCode();
        String newPassword = TestUsers.randomPassword();
        PasswordResetRequests.confirm(email, code, newPassword).then().statusCode(200);

        assertRefused(PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()));

        AuthRequests.login(username, newPassword).then().statusCode(200);
    }

    @Test
    void fourWrongCodesLeaveTheRightOneWorking() {
        String code = startAndReadCode();
        for (int i = 1; i < MAX_CODE_ATTEMPTS; i++) {
            assertRefused(PasswordResetRequests.confirm(email, otherThan(code), TestUsers.randomPassword()));
        }

        PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()).then().statusCode(200);
    }

    @Test
    void theFifthWrongCodeInvalidatesIt() {
        String code = startAndReadCode();
        for (int i = 0; i < MAX_CODE_ATTEMPTS; i++) {
            assertRefused(PasswordResetRequests.confirm(email, otherThan(code), TestUsers.randomPassword()));
        }

        assertRefused(PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()));

        AuthRequests.login(username, oldPassword).then().statusCode(200);
    }

    @Test
    void aNewStartReplacesTheCodeWithFiveAttemptsAgain() {
        String first = startAndReadCode();
        for (int i = 0; i < MAX_CODE_ATTEMPTS; i++) {
            PasswordResetRequests.confirm(email, otherThan(first), TestUsers.randomPassword());
        }

        String second = startAndReadCode();

        if (!first.equals(second)) {
            assertRefused(PasswordResetRequests.confirm(email, first, TestUsers.randomPassword()));
        }
        PasswordResetRequests.confirm(email, second, TestUsers.randomPassword()).then().statusCode(200);
    }

    @Test
    void aNewPasswordShorterThanEightCharactersIsAnInvalidField() {
        JsonPath problem = assertProblem(PasswordResetRequests.confirm(email, "123456", "1234567"), 400,
                "Bad Request", PasswordResetRequests.CONFIRM);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("newPassword");
    }

    @Test
    void twoConcurrentConfirmationsWithTheRightCodeResetOnce() throws Exception {
        String code = startAndReadCode();
        CountDownLatch ready = new CountDownLatch(2);
        Callable<Integer> confirm = () -> {
            ready.countDown();
            ready.await();
            return PasswordResetRequests.confirm(email, code, TestUsers.randomPassword()).statusCode();
        };

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            List<Future<Integer>> results = pool.invokeAll(List.of(confirm, confirm), 60, TimeUnit.SECONDS);
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 400);
    }

    /** One problem for every refusal: the same status and the same detail. */
    private static void assertRefused(Response response) {
        JsonPath problem = assertProblem(response, 400, "Bad Request", PasswordResetRequests.CONFIRM);
        assertThat(problem.getString("detail")).isEqualTo(REFUSED);
        assertThat(problem.getList("errors")).isNull();
    }

    private String startAndReadCode() {
        PasswordResetRequests.start(email).then().statusCode(204);
        emailsSent++;
        return awaitCode(mailbox, email, emailsSent);
    }

    private String refreshTokenOfANewLogin() {
        Response login = AuthRequests.login(username, oldPassword);
        login.then().statusCode(200);
        return login.jsonPath().getString("refreshToken");
    }
}
