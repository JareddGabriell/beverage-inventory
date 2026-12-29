package app.beverageinventory.api.auth;

import static app.beverageinventory.api.http.ProblemAssertions.REQUEST_ID;
import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.api.http.TestTokens;
import app.beverageinventory.service.auth.PasswordHashes;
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
import javax.sql.DataSource;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * POST /auth/login (#47): a username and a password in, a 15-minute access
 * token out; one response for every kind of failed login; 5 failures in a
 * row lock the username for 15 minutes.
 */
@QuarkusTest
class LoginIT {

    private static final String LOGIN = "/auth/login";
    private static final int LIMIT = 5;
    private static final Duration LOCK = Duration.ofMinutes(15);

    @Inject
    DataSource dataSource;

    @Inject
    JWTParser parser;

    @Inject
    TestClock clock;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;

    @BeforeEach
    void open() {
        users = new TestUsers(dataSource, hashes);
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        users.close();
    }

    @Test
    void aValidLoginReturnsAnAccessTokenForFifteenMinutes() throws SQLException, ParseException {
        String username = TestUsers.uniqueUsername("gerente");
        String password = TestUsers.randomPassword();
        UUID id = users.create(username, password, "manager", true);

        Response response = login(username, password);

        response.then().statusCode(200).contentType(ContentType.JSON);
        JsonPath body = response.jsonPath();
        assertThat(body.getString("tokenType")).isEqualTo("Bearer");
        assertThat(body.getLong("expiresIn")).isEqualTo(LOCK.toSeconds());
        JsonWebToken token = parser.parse(body.getString("accessToken"));
        assertThat(token.getSubject()).isEqualTo(id.toString());
        assertThat(token.getGroups()).containsExactly("manager");
        assertThat(token.getIssuer()).isEqualTo(TestTokens.ISSUER);
        assertThat(token.getExpirationTime() - token.getIssuedAtTime()).isEqualTo(Duration.ofMinutes(15).toSeconds());
    }

    /** The app keeps the user with the session, so it can open offline (#53). */
    @Test
    void aValidLoginReturnsTheUser() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        UUID id = users.create(username, password, "staff", true);

        JsonPath body = login(username, password).then().statusCode(200).extract().jsonPath();

        assertThat(body.getMap("user")).isEqualTo(
                Map.of("id", id.toString(), "username", username, "role", "staff"));
    }

    @Test
    void theUsernameMatchesWhateverItsCase() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        users.create(username, password, "staff", true);

        JsonPath body = login(username.toUpperCase(java.util.Locale.ROOT), password).then().statusCode(200).extract()
                .jsonPath();

        assertThat(body.getString("user.username")).as("the username as it was created").isEqualTo(username);
    }

    @Test
    void theTokenOpensTheEndpointsOfItsRoleOnly() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        UUID id = users.create(username, password, "staff", true);
        String token = login(username, password).jsonPath().getString("accessToken");

        given().auth().oauth2(token).when().get("/test/access/signed-in")
                .then().statusCode(200).body(org.hamcrest.Matchers.equalTo(id.toString()));
        given().auth().oauth2(token).when().get("/test/access/manager-only")
                .then().statusCode(403);
    }

    @Test
    void aWrongPasswordAnUnknownUserAndAnInactiveUserGetTheSameResponse() throws SQLException {
        String active = TestUsers.uniqueUsername("ana");
        String inactive = TestUsers.uniqueUsername("bruno");
        String password = TestUsers.randomPassword();
        users.create(active, password, "staff", true);
        users.create(inactive, password, "staff", false);

        List<Response> responses = List.of(
                login(active, TestUsers.randomPassword()),
                login(TestUsers.uniqueUsername("ninguem"), password),
                login(inactive, password));

        for (Response response : responses) {
            assertProblem(response, 401, "Unauthorized", LOGIN);
        }
        assertThat(responses).extracting(LoginIT::withoutRequestId).containsOnly(withoutRequestId(responses.get(0)));
        assertThat(responses).extracting(response -> response.header("WWW-Authenticate"))
                .containsOnly(responses.get(0).header("WWW-Authenticate"));
    }

    /**
     * An unknown username is checked against a stand-in bcrypt hash, so it
     * costs about as much as a wrong password and the response time does not
     * tell which usernames exist. Without the stand-in hash it is about 50
     * times faster, so half is a wide margin for a busy machine.
     */
    @Test
    void anUnknownUsernameTakesAsLongAsAWrongPassword() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        users.create(username, password, "staff", true);
        login(username, password).then().statusCode(200);

        List<Long> wrongPassword = new ArrayList<>();
        List<Long> unknownUser = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            wrongPassword.add(timed(username, TestUsers.randomPassword()));
            unknownUser.add(timed(TestUsers.uniqueUsername("ninguem"), password));
        }

        assertThat(median(unknownUser)).as("median ns of an unknown username, against %s for a wrong password",
                median(wrongPassword)).isGreaterThan(median(wrongPassword) / 2);
    }

    @Test
    void aBlankUsernameOrPasswordIsA400() {
        Response response = given().contentType(ContentType.JSON)
                .body("{\"username\": \" \", \"password\": \"\"}")
                .when().post(LOGIN);

        JsonPath problem = assertProblem(response, 400, "Bad Request", LOGIN);
        assertThat(problem.getList("errors.field", String.class)).containsExactly("password", "username");
    }

    /**
     * Every username tried is kept in memory for the lock time, so its length
     * is bounded; bcrypt reads only the first 72 bytes of a password anyway.
     */
    @Test
    void aUsernameOrPasswordAboveTheMaximumLengthIsA400() {
        Response response = login("a".repeat(101), "p".repeat(129));

        JsonPath problem = assertProblem(response, 400, "Bad Request", LOGIN);
        assertThat(problem.getList("errors.field", String.class)).containsExactly("password", "username");
    }

    @Test
    void aUsernameAndPasswordAtTheMaximumLengthAreAccepted() throws SQLException {
        String username = TestUsers.uniqueUsername("a".repeat(91));
        String password = "p".repeat(128);
        users.create(username, password, "staff", true);

        login(username, password).then().statusCode(200);
    }

    @Test
    void theFifthFailureLocksTheUsername() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        users.create(username, password, "staff", true);
        failLogins(username, LIMIT);

        Response response = login(username, password);

        assertProblem(response, 429, "Too Many Requests", LOGIN);
        assertThat(Long.parseLong(response.header("Retry-After"))).isBetween(LOCK.toSeconds() - 30, LOCK.toSeconds());
    }

    @Test
    void anUnknownUsernameIsLockedTheSameWay() {
        String username = TestUsers.uniqueUsername("ninguem");
        failLogins(username, LIMIT);

        Response response = login(username, TestUsers.randomPassword());

        assertProblem(response, 429, "Too Many Requests", LOGIN);
    }

    @Test
    void theLockEndsAfterFifteenMinutes() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        users.create(username, password, "staff", true);
        failLogins(username, LIMIT);

        clock.advance(LOCK.minusMinutes(1));
        Response stillLocked = login(username, password);
        clock.advance(Duration.ofMinutes(1));
        Response unlocked = login(username, password);

        assertProblem(stillLocked, 429, "Too Many Requests", LOGIN);
        assertThat(Long.parseLong(stillLocked.header("Retry-After"))).isBetween(1L, 60L);
        unlocked.then().statusCode(200);
    }

    @Test
    void aSuccessfulLoginResetsTheCount() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        users.create(username, password, "staff", true);
        failLogins(username, LIMIT - 1);
        login(username, password).then().statusCode(200);

        failLogins(username, LIMIT - 1);

        login(username, password).then().statusCode(200);
    }

    @Test
    void theLogsCarryPublicIdsButNoUsernamePasswordOrToken() throws SQLException {
        String username = TestUsers.uniqueUsername("ana");
        String password = TestUsers.randomPassword();
        String wrongPassword = TestUsers.randomPassword();
        String unknown = TestUsers.uniqueUsername("ninguem");
        UUID id = users.create(username, password, "staff", true);

        try (CapturedLogs logs = CapturedLogs.install()) {
            Response success = login(username, password);
            failLogins(username, LIMIT);
            login(username, password);
            login(unknown, wrongPassword);
            String token = success.jsonPath().getString("accessToken");

            assertThat(logs.lines())
                    .as("log lines of the logins")
                    .noneSatisfy(line -> assertThat(line.message() + line.thrownText())
                            .containsAnyOf(username, password, wrongPassword, unknown, token));
            assertThat(logs.lines())
                    .filteredOn(line -> success.header(REQUEST_ID).equals(line.requestId()))
                    .as("the successful login is logged with the user id")
                    .anySatisfy(line -> assertThat(line.message()).contains(id.toString()));
        }
    }

    private void failLogins(String username, int times) {
        for (int i = 0; i < times; i++) {
            login(username, TestUsers.randomPassword()).then().statusCode(401);
        }
    }

    private static Response login(String username, String password) {
        return AuthRequests.login(username, password);
    }

    private static long timed(String username, String password) {
        long start = System.nanoTime();
        login(username, password).then().statusCode(401);
        return System.nanoTime() - start;
    }

    private static long median(List<Long> values) {
        return values.stream().sorted().toList().get(values.size() / 2);
    }

    private static Map<String, Object> withoutRequestId(Response response) {
        Map<String, Object> problem = new java.util.HashMap<>(response.jsonPath().getMap(""));
        problem.remove("requestId");
        return problem;
    }
}
