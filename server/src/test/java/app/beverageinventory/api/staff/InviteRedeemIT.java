package app.beverageinventory.api.staff;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static app.beverageinventory.api.staff.StaffRequests.wrongSecretOf;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestClock;
import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.smallrye.jwt.auth.principal.JWTParser;
import io.smallrye.jwt.auth.principal.ParseException;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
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
 * POST /auth/invite/redeem (#52). A new-staff invite takes the id the app
 * generated, a username and a password, and creates the staff
 * account; a reset invite takes a new password, keeps the username and
 * revokes every refresh token family of the staff member. Both return a
 * session, as a login does. A code works once and for 72 hours. A wrong
 * secret is an attempt on its invite and the 5th invalidates it; a right code,
 * in a check or a redeem, uses none (decided on #52, 2026-12-24).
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

    @Inject
    JWTParser parser;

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

    @Test
    void aNewStaffInviteCreatesTheStaffAccountAndReturnsItsSession() throws ParseException, SQLException {
        String code = requests.newStaffInvite();
        UUID id = UUID.randomUUID();
        users.deleteAfterwards(id);
        String username = TestUsers.uniqueUsername("equipe");
        String password = TestUsers.randomPassword();

        Response response = StaffRequests.redeemNew(code, id, username, password);

        response.then().statusCode(200).contentType(ContentType.JSON);
        JsonPath body = response.jsonPath();
        JsonWebToken token = parser.parse(body.getString("accessToken"));
        assertThat(token.getSubject()).isEqualTo(id.toString());
        assertThat(token.getGroups()).containsExactly("staff");
        assertThat(body.getMap("user")).isEqualTo(
                Map.of("id", id.toString(), "username", username, "role", "staff"));
        assertThat(storedNameOf(id)).isNull();
        StaffRequests.refresh(body.getString("refreshToken")).then().statusCode(200);
        StaffRequests.login(username, password).then().statusCode(200);
    }

    /** An app from before #122 still sends one. */
    @Test
    void aNameSentByAnOlderAppIsIgnoredAndNotStored() throws SQLException {
        String code = requests.newStaffInvite();
        UUID id = UUID.randomUUID();
        users.deleteAfterwards(id);

        StaffRequests.post(StaffRequests.REDEEM, Map.of("code", code, "id", id.toString(), "name", "Nova Pessoa",
                "username", TestUsers.uniqueUsername("equipe"), "password", TestUsers.randomPassword()))
                .then().statusCode(200);

        assertThat(storedNameOf(id)).isNull();
    }

    @Test
    void aCodeWorksOnce() {
        String code = requests.newStaffInvite();
        UUID first = UUID.randomUUID();
        users.deleteAfterwards(first);
        StaffRequests.redeemNew(code, first, TestUsers.uniqueUsername("equipe"),
                TestUsers.randomPassword()).then().statusCode(200);
        UUID second = UUID.randomUUID();
        users.deleteAfterwards(second);

        assertRefused(StaffRequests.redeemNew(code, second, TestUsers.uniqueUsername("equipe"),
                TestUsers.randomPassword()));
        assertRefused(StaffRequests.check(code), StaffRequests.CHECK);
    }

    @Test
    void anExpiredCodeIsRefusedAndCreatesNoAccount() {
        String code = requests.newStaffInvite();
        clock.advance(Duration.ofDays(3));
        String username = TestUsers.uniqueUsername("equipe");
        String password = TestUsers.randomPassword();

        assertRefused(StaffRequests.redeemNew(code, UUID.randomUUID(), username, password));

        StaffRequests.login(username, password).then().statusCode(401);
    }

    @Test
    void aTakenUsernameIsAConflictAndTheInviteStillWorks() throws SQLException {
        String taken = TestUsers.uniqueUsername("equipe");
        users.create(taken, TestUsers.randomPassword(), "staff", true);
        String code = requests.newStaffInvite();

        assertProblem(StaffRequests.redeemNew(code, UUID.randomUUID(), taken.toUpperCase(
                java.util.Locale.ROOT), TestUsers.randomPassword()), 409, "Conflict", StaffRequests.REDEEM);

        UUID id = UUID.randomUUID();
        users.deleteAfterwards(id);
        StaffRequests.redeemNew(code, id, TestUsers.uniqueUsername("equipe"),
                TestUsers.randomPassword()).then().statusCode(200);
    }

    @Test
    void aNewStaffInviteNeedsTheIdAndTheUsername() {
        String code = requests.newStaffInvite();

        JsonPath problem = assertProblem(StaffRequests.redeemReset(code, TestUsers.randomPassword()), 400,
                "Bad Request", StaffRequests.REDEEM);

        assertThat(problem.getList("errors.field")).containsExactly("id", "username");
        StaffRequests.check(code).then().statusCode(200);
    }

    @Test
    void aShortPasswordIsAnInvalidField() {
        String code = requests.newStaffInvite();

        JsonPath problem = assertProblem(StaffRequests.redeemNew(code, UUID.randomUUID(),
                TestUsers.uniqueUsername("equipe"), "curta"), 400, "Bad Request", StaffRequests.REDEEM);

        assertThat(problem.getList("errors.field")).containsExactly("password");
    }

    @Test
    void theFifthWrongCodeInvalidatesTheInvite() {
        String code = requests.newStaffInvite();
        for (int i = 0; i < MAX_WRONG_CODES; i++) {
            assertRefused(StaffRequests.check(wrongSecretOf(code)), StaffRequests.CHECK);
        }

        assertRefused(StaffRequests.check(code), StaffRequests.CHECK);
        assertRefused(StaffRequests.redeemNew(code, UUID.randomUUID(),
                TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword()));
    }

    @Test
    void wrongCodesInARedeemCountAsInACheck() {
        String code = requests.newStaffInvite();
        for (int i = 0; i < MAX_WRONG_CODES; i++) {
            assertRefused(StaffRequests.redeemNew(wrongSecretOf(code), UUID.randomUUID(),
                    TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword()));
        }

        assertRefused(StaffRequests.check(code), StaffRequests.CHECK);
    }

    @Test
    void fourWrongCodesLeaveTheRightOneWorkingAndRightChecksUseNoAttempt() {
        String code = requests.newStaffInvite();
        for (int i = 0; i < MAX_WRONG_CODES - 1; i++) {
            assertRefused(StaffRequests.check(wrongSecretOf(code)), StaffRequests.CHECK);
        }
        for (int i = 0; i < MAX_WRONG_CODES; i++) {
            StaffRequests.check(code).then().statusCode(200);
        }
        UUID id = UUID.randomUUID();
        users.deleteAfterwards(id);

        StaffRequests.redeemNew(code, id, TestUsers.uniqueUsername("equipe"),
                TestUsers.randomPassword()).then().statusCode(200);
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
    void twoConcurrentRedeemsOfOneCodeCreateOneAccount() throws Exception {
        String code = requests.newStaffInvite();
        CountDownLatch ready = new CountDownLatch(2);
        List<Callable<Integer>> redeems = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            UUID id = UUID.randomUUID();
            users.deleteAfterwards(id);
            String username = TestUsers.uniqueUsername("equipe");
            redeems.add(() -> {
                ready.countDown();
                ready.await();
                return StaffRequests.redeemNew(code, id, username, TestUsers.randomPassword())
                        .statusCode();
            });
        }

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (Future<Integer> result : pool.invokeAll(redeems, 60, TimeUnit.SECONDS)) {
                statuses.add(result.get());
            }
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 400);
    }

    @Test
    void theCodeIsRequired() {
        JsonPath problem = assertProblem(StaffRequests.post(StaffRequests.REDEEM, Map.of("password",
                TestUsers.randomPassword())), 400, "Bad Request", StaffRequests.REDEEM);

        assertThat(problem.getList("errors.field")).containsExactly("code");
    }

    private String storedNameOf(UUID id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement("SELECT name FROM app_user WHERE id = ?")) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    throw new AssertionError("no account " + id);
                }
                return row.getString("name");
            }
        }
    }

    private static void assertRefused(Response response) {
        assertRefused(response, StaffRequests.REDEEM);
    }

    private static void assertRefused(Response response, String path) {
        JsonPath problem = assertProblem(response, 400, "Bad Request", path);
        assertThat(problem.getString("detail")).isEqualTo(StaffInviteIT.REFUSED);
    }
}
