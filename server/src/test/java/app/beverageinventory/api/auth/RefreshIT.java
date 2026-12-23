package app.beverageinventory.api.auth;

import static app.beverageinventory.api.auth.AuthRequests.LOGOUT;
import static app.beverageinventory.api.auth.AuthRequests.REFRESH;
import static app.beverageinventory.api.auth.AuthRequests.login;
import static app.beverageinventory.api.auth.AuthRequests.logout;
import static app.beverageinventory.api.auth.AuthRequests.post;
import static app.beverageinventory.api.auth.AuthRequests.refresh;
import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import io.smallrye.jwt.auth.principal.JWTParser;
import io.smallrye.jwt.auth.principal.ParseException;
import jakarta.inject.Inject;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.eclipse.microprofile.jwt.JsonWebToken;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Refresh tokens (#48): login returns one valid for 30 days from its issue,
 * each refresh rotates it, a use more than 60 seconds after rotation revokes
 * the family, and logout revokes the family (decided on the issue,
 * 2026-12-23). Within those 60 seconds, a rotated token presented again is
 * rotated again (changed on the issue, 2026-12-23), so a retry after a lost
 * response, or two refreshes at once, keep the session.
 */
@QuarkusTest
class RefreshIT {

    private static final Duration LIFETIME = Duration.ofDays(30);
    private static final Duration GRACE = Duration.ofSeconds(60);
    private static final Duration PAST_GRACE = GRACE.plusSeconds(1);

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    @Inject
    JWTParser parser;

    @Inject
    TestClock clock;

    private TestUsers users;
    private String username;
    private String password;
    private UUID userId;

    @BeforeEach
    void open() throws SQLException {
        users = new TestUsers(dataSource, hashes);
        username = TestUsers.uniqueUsername("ana");
        password = TestUsers.randomPassword();
        userId = users.create(username, password, "staff", true);
    }

    @AfterEach
    void close() throws SQLException {
        clock.reset();
        users.close();
    }

    @Test
    void aLoginReturnsARandomRefreshTokenForThirtyDays() {
        JsonPath first = login(username, password).then().statusCode(200).extract().jsonPath();
        JsonPath second = login(username, password).then().statusCode(200).extract().jsonPath();

        assertThat(first.getString("refreshToken")).matches("[A-Za-z0-9_-]{43}");
        assertThat(first.getLong("refreshExpiresIn")).isEqualTo(LIFETIME.toSeconds());
        assertThat(second.getString("refreshToken")).isNotEqualTo(first.getString("refreshToken"));
    }

    @Test
    void onlyTheSha256OfTheRefreshTokenIsStored() throws SQLException {
        String token = loginForRefreshToken();

        assertThat(storedHashes()).containsExactly(sha256(token));
    }

    @Test
    void aRefreshReturnsANewAccessTokenAndANewRefreshToken() throws ParseException {
        String token = loginForRefreshToken();

        Response response = refresh(token);

        JsonPath body = response.then().statusCode(200).extract().jsonPath();
        JsonWebToken access = parser.parse(body.getString("accessToken"));
        assertThat(access.getSubject()).isEqualTo(userId.toString());
        assertThat(access.getGroups()).containsExactly("staff");
        assertThat(body.getString("tokenType")).isEqualTo("Bearer");
        assertThat(body.getLong("expiresIn")).isEqualTo(Duration.ofMinutes(15).toSeconds());
        assertThat(body.getString("refreshToken")).isNotEqualTo(token).matches("[A-Za-z0-9_-]{43}");
        assertThat(body.getLong("refreshExpiresIn")).isEqualTo(LIFETIME.toSeconds());
    }

    /** The app keeps the user with the session (#53). */
    @Test
    void aRefreshReturnsTheUser() {
        JsonPath body = refresh(loginForRefreshToken()).then().statusCode(200).extract().jsonPath();

        assertThat(body.getString("user.id")).isEqualTo(userId.toString());
        assertThat(body.getString("user.name")).isEqualTo(TestUsers.NAME);
        assertThat(body.getString("user.role")).isEqualTo("staff");
    }

    @Test
    void eachNewRefreshTokenRefreshesInTurn() {
        String token = loginForRefreshToken();

        for (int i = 0; i < 3; i++) {
            token = refreshForRefreshToken(token);
        }
    }

    @Test
    void aRotatedTokenUsedAgainAfterSixtySecondsRevokesTheFamily() {
        String first = loginForRefreshToken();
        String second = refreshForRefreshToken(first);
        clock.advance(PAST_GRACE);

        Response reuse = refresh(first);

        assertRefused(reuse);
        assertRefused(refresh(second));
    }

    /** A retry after a lost response: the client presents the token it already rotated. */
    @Test
    void aRotatedTokenPresentedAgainWithinSixtySecondsIsRotatedAgain() {
        String first = loginForRefreshToken();
        String second = refreshForRefreshToken(first);
        clock.advance(GRACE.minusSeconds(1));

        String third = refreshForRefreshToken(first);

        assertThat(third).isNotEqualTo(second).isNotEqualTo(first);
        refresh(third).then().statusCode(200);
        refresh(second).then().statusCode(200);
    }

    @Test
    void afterTheGraceWindowTheTokenRotatedAgainIsAReuseToo() {
        String first = loginForRefreshToken();
        refreshForRefreshToken(first);
        String again = refreshForRefreshToken(first);
        clock.advance(PAST_GRACE);

        assertRefused(refresh(first));
        assertRefused(refresh(again));
    }

    @Test
    void aReuseLeavesTheFamiliesOfOtherDevicesAlone() {
        String phone = loginForRefreshToken();
        String tablet = loginForRefreshToken();
        refreshForRefreshToken(phone);
        clock.advance(PAST_GRACE);

        refresh(phone);

        refresh(tablet).then().statusCode(200);
    }

    @Test
    void aTokenExpiresThirtyDaysAfterItsIssue() {
        String almost = loginForRefreshToken();
        String expired = loginForRefreshToken();

        clock.advance(LIFETIME.minusMinutes(1));
        Response beforeExpiry = refresh(almost);
        clock.advance(Duration.ofMinutes(1));
        Response atExpiry = refresh(expired);

        beforeExpiry.then().statusCode(200);
        assertRefused(atExpiry);
    }

    @Test
    void eachRefreshExtendsTheSessionByThirtyDays() {
        String token = loginForRefreshToken();
        clock.advance(Duration.ofDays(20));
        String renewed = refreshForRefreshToken(token);

        clock.advance(Duration.ofDays(20));

        refresh(renewed).then().statusCode(200);
    }

    /**
     * Two refreshes with one token at once: one retires the token, and the
     * other, inside the grace window, gets new tokens too. The family stays.
     */
    @Test
    void twoConcurrentRefreshesWithOneTokenBothGetNewTokens() throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 3; round++) {
                String token = loginForRefreshToken();
                CountDownLatch start = new CountDownLatch(1);
                List<Future<Response>> calls = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    calls.add(pool.submit(() -> {
                        start.await();
                        return refresh(token);
                    }));
                }
                start.countDown();
                List<Response> responses = results(calls);

                assertThat(responses).extracting(Response::statusCode).as("round %d", round)
                        .containsExactly(200, 200);
                for (Response response : responses) {
                    refresh(response.jsonPath().getString("refreshToken")).then().statusCode(200);
                }
            }
        }
    }

    @Test
    void logoutRevokesTheFamily() {
        String first = loginForRefreshToken();
        String second = refreshForRefreshToken(first);

        logout(second).then().statusCode(204);

        assertRefused(refresh(second));
    }

    @Test
    void logoutLeavesTheFamiliesOfOtherDevicesAlone() {
        String phone = loginForRefreshToken();
        String tablet = loginForRefreshToken();

        logout(phone).then().statusCode(204);

        refresh(tablet).then().statusCode(200);
    }

    @Test
    void logoutWithAnUnknownOrAlreadyRevokedTokenStillSucceeds() {
        String token = loginForRefreshToken();
        logout(token).then().statusCode(204);

        logout(token).then().statusCode(204);
        logout(unknownToken()).then().statusCode(204);
    }

    @Test
    void aDeactivatedUserCannotRefresh() throws SQLException {
        String token = loginForRefreshToken();

        users.deactivate(userId);

        assertRefused(refresh(token));
    }

    @Test
    void everyRefusedRefreshGetsTheSameResponse() throws SQLException {
        String reused = loginForRefreshToken();
        refreshForRefreshToken(reused);
        clock.advance(PAST_GRACE);
        String loggedOut = loginForRefreshToken();
        logout(loggedOut);
        String expired = loginForRefreshToken();
        String ofInactiveUser = loginForRefreshToken();

        List<Response> responses = new ArrayList<>();
        responses.add(refresh(unknownToken()));
        responses.add(refresh(reused));
        responses.add(refresh(loggedOut));
        clock.advance(LIFETIME);
        responses.add(refresh(expired));
        clock.reset();
        users.deactivate(userId);
        responses.add(refresh(ofInactiveUser));

        responses.forEach(RefreshIT::assertRefused);
        assertThat(responses).extracting(RefreshIT::withoutRequestId).containsOnly(withoutRequestId(responses.get(0)));
    }

    @Test
    void aBlankRefreshTokenIsA400() {
        for (String path : new String[] {REFRESH, LOGOUT}) {
            Response response = post(path, Map.of("refreshToken", " "));

            JsonPath problem = assertProblem(response, 400, "Bad Request", path);
            assertThat(problem.getList("errors.field", String.class)).containsExactly("refreshToken");
        }
    }

    @Test
    void aReuseIsLoggedWithTheFamilyIdAndNoTokenReachesTheLogs() throws SQLException {
        try (CapturedLogs logs = CapturedLogs.install()) {
            String first = loginForRefreshToken();
            String second = refreshForRefreshToken(first);
            String again = refreshForRefreshToken(first);
            clock.advance(PAST_GRACE);
            refresh(first);
            String third = loginForRefreshToken();
            logout(third);
            UUID family = familyOf(first);

            assertThat(logs.lines())
                    .noneSatisfy(line -> assertThat(line.message() + line.thrownText())
                            .containsAnyOf(first, second, again, third));
            assertThat(logs.lines())
                    .as("the reuse names the revoked family")
                    .anySatisfy(line -> assertThat(line.message()).contains("reused").contains(family.toString()));
        }
    }

    private String loginForRefreshToken() {
        return refreshTokenOf(login(username, password));
    }

    private static String refreshForRefreshToken(String token) {
        return refreshTokenOf(refresh(token));
    }

    private static String refreshTokenOf(Response response) {
        String token = response.then().statusCode(200).extract().jsonPath().getString("refreshToken");
        assertThat(token).as("refreshToken of %s", response.asString()).isNotBlank();
        return token;
    }

    private static void assertRefused(Response response) {
        assertProblem(response, 401, "Unauthorized", REFRESH);
        assertThat(response.header("WWW-Authenticate")).startsWith("Bearer");
    }

    private static String unknownToken() {
        return UUID.randomUUID().toString().replace("-", "") + "AbCdEfGhIjK";
    }

    private List<byte[]> storedHashes() throws SQLException {
        List<byte[]> hashesOfUser = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement query = connection.prepareStatement("SELECT t.token_hash FROM refresh_token t"
                        + " JOIN refresh_token_family f ON f.id = t.family_id WHERE f.user_id = ?")) {
            query.setObject(1, userId);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    hashesOfUser.add(rows.getBytes(1));
                }
            }
        }
        return hashesOfUser;
    }

    private UUID familyOf(String token) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement query = connection.prepareStatement(
                        "SELECT family_id FROM refresh_token WHERE token_hash = ?")) {
            query.setBytes(1, sha256(token));
            try (ResultSet rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new AssertionError("the refresh token is not stored");
                }
                return rows.getObject(1, UUID.class);
            }
        }
    }

    private static byte[] sha256(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the JDK has no SHA-256", e);
        }
    }

    private static List<Response> results(List<Future<Response>> calls)
            throws InterruptedException, ExecutionException, TimeoutException {
        List<Response> responses = new ArrayList<>();
        for (Future<Response> call : calls) {
            responses.add(call.get(30, TimeUnit.SECONDS));
        }
        return responses;
    }

    private static Map<String, Object> withoutRequestId(Response response) {
        Map<String, Object> problem = new HashMap<>(response.jsonPath().getMap(""));
        problem.remove("requestId");
        return problem;
    }
}
