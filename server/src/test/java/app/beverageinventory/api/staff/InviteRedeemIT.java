package app.beverageinventory.api.staff;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static app.beverageinventory.api.staff.StaffRequests.wrongSecretOf;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestClock;
import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /auth/invite/redeem (#52): a reset invite takes a new password, keeps
 * the username, revokes every refresh token family of the staff member and
 * returns a session, as a login does. A code works once and for 72 hours. A
 * wrong secret is an attempt on its invite and the 5th invalidates it; a right
 * code, in a check or a redeem, uses none (decided on #52, 2026-12-24). A
 * new-staff invite is redeemed in two steps instead (#137, StaffSignUpIT).
 */
@QuarkusTest
class InviteRedeemIT {

    private static final int MAX_WRONG_CODES = 5;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    @Inject
    TestClock clock;

    private TestUsers users;
    private StaffRequests requests;

    @BeforeEach
    void open() {
        users = TestUsers.open(dataSource, hashes);
        requests = new StaffRequests(dataSource);
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        requests.close();
        users.close();
    }

    /** The account of a new staff member needs a confirmed email: api.staff.StaffSignUpIT. */
    @Test
    void aNewStaffInviteIsNotRedeemedHereAndStaysUsable() {
        String code = requests.newStaffInvite();
        UUID id = UUID.randomUUID();
        users.deleteAfterwards(id);
        String username = TestUsers.uniqueUsername("equipe");
        String password = TestUsers.randomPassword();

        // The request of an app from before #137, which has no email.
        assertProblem(StaffRequests.redeemNew(code, id, username, password), 400, "Bad Request",
                StaffRequests.REDEEM);

        StaffRequests.login(username, password).then().statusCode(401);
        StaffRequests.check(code).then().statusCode(200);
    }

    @Test
    void anExpiredCodeIsRefusedAndThePasswordStays() throws SQLException {
        String username = TestUsers.uniqueUsername("equipe");
        String password = TestUsers.randomPassword();
        String code = requests.resetInvite(users.create(username, password, "staff", true));
        clock.advance(Duration.ofDays(3));

        assertRefused(StaffRequests.redeemReset(code, TestUsers.randomPassword()));

        StaffRequests.login(username, password).then().statusCode(200);
    }

    @Test
    void aShortPasswordIsAnInvalidField() throws SQLException {
        JsonPath problem = assertProblem(StaffRequests.redeemReset(resetInvite(), "curta"), 400, "Bad Request",
                StaffRequests.REDEEM);

        assertThat(problem.getList("errors.field")).containsExactly("password");
    }

    @Test
    void theFifthWrongCodeInvalidatesTheInvite() throws SQLException {
        String code = resetInvite();
        for (int i = 0; i < MAX_WRONG_CODES; i++) {
            assertRefused(StaffRequests.check(wrongSecretOf(code)), StaffRequests.CHECK);
        }

        assertRefused(StaffRequests.check(code), StaffRequests.CHECK);
        assertRefused(StaffRequests.redeemReset(code, TestUsers.randomPassword()));
    }

    @Test
    void wrongCodesInARedeemCountAsInACheck() throws SQLException {
        String code = resetInvite();
        for (int i = 0; i < MAX_WRONG_CODES; i++) {
            assertRefused(StaffRequests.redeemReset(wrongSecretOf(code), TestUsers.randomPassword()));
        }

        assertRefused(StaffRequests.check(code), StaffRequests.CHECK);
    }

    @Test
    void fourWrongCodesLeaveTheRightOneWorkingAndRightChecksUseNoAttempt() throws SQLException {
        String code = resetInvite();
        for (int i = 0; i < MAX_WRONG_CODES - 1; i++) {
            assertRefused(StaffRequests.check(wrongSecretOf(code)), StaffRequests.CHECK);
        }
        for (int i = 0; i < MAX_WRONG_CODES; i++) {
            StaffRequests.check(code).then().statusCode(200);
        }

        StaffRequests.redeemReset(code, TestUsers.randomPassword()).then().statusCode(200);
    }

    @Test
    void twoConcurrentRedeemsOfOneCodeChangeThePasswordOnce() throws Exception {
        String code = resetInvite();
        CountDownLatch ready = new CountDownLatch(2);
        Callable<Integer> redeem = () -> {
            ready.countDown();
            ready.await();
            return StaffRequests.redeemReset(code, TestUsers.randomPassword()).statusCode();
        };

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (Future<Integer> result : pool.invokeAll(List.of(redeem, redeem), 60, TimeUnit.SECONDS)) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 400);
    }

    @Test
    void aResetInviteSetsTheNewPasswordKeepsTheUsernameAndRevokesTheOldSessions() throws SQLException {
        String username = TestUsers.uniqueUsername("equipe");
        String oldPassword = TestUsers.randomPassword();
        UUID staff = users.create(username, oldPassword, "staff", true);
        String firstDevice = StaffRequests.refreshTokenOfANewLogin(username, oldPassword);
        String secondDevice = StaffRequests.refreshTokenOfANewLogin(username, oldPassword);
        String code = requests.resetInvite(staff);
        String newPassword = TestUsers.randomPassword();

        Response response = StaffRequests.redeemReset(code, newPassword);

        response.then().statusCode(200);
        assertThat(response.jsonPath().getMap("user")).isEqualTo(
                Map.of("id", staff.toString(), "username", username, "role", "staff"));
        StaffRequests.refresh(response.jsonPath().getString("refreshToken")).then().statusCode(200);
        StaffRequests.refresh(firstDevice).then().statusCode(401);
        StaffRequests.refresh(secondDevice).then().statusCode(401);
        StaffRequests.login(username, newPassword).then().statusCode(200);
        StaffRequests.login(username, oldPassword).then().statusCode(401);
        assertRefused(StaffRequests.redeemReset(code, TestUsers.randomPassword()));
    }

    @Test
    void aResetInviteIgnoresAnIdAndAUsername() throws SQLException {
        String username = TestUsers.uniqueUsername("equipe");
        UUID staff = users.create(username, TestUsers.randomPassword(), "staff", true);
        String code = requests.resetInvite(staff);
        String newPassword = TestUsers.randomPassword();

        StaffRequests.redeemNew(code, UUID.randomUUID(), TestUsers.uniqueUsername("outro"),
                newPassword).then().statusCode(200);

        Response login = StaffRequests.login(username, newPassword);
        login.then().statusCode(200);
        assertThat(login.jsonPath().getString("user.id")).isEqualTo(staff.toString());
        assertThat(login.jsonPath().getString("user.username")).isEqualTo(username);
    }

    @Test
    void theCodeIsRequired() {
        JsonPath problem = assertProblem(StaffRequests.post(StaffRequests.REDEEM, Map.of("password",
                TestUsers.randomPassword())), 400, "Bad Request", StaffRequests.REDEEM);

        assertThat(problem.getList("errors.field")).containsExactly("code");
    }

    /** A reset invite for a new staff member of this test. */
    private String resetInvite() throws SQLException {
        return requests.resetInvite(users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(),
                "staff", true));
    }

    private static void assertRefused(Response response) {
        assertRefused(response, StaffRequests.REDEEM);
    }

    private static void assertRefused(Response response, String path) {
        JsonPath problem = assertProblem(response, 400, "Bad Request", path);
        assertThat(problem.getString("detail")).isEqualTo(StaffInviteIT.REFUSED);
    }
}
