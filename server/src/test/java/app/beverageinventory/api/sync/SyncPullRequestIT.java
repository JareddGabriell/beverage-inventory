package app.beverageinventory.api.sync;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static app.beverageinventory.api.sync.SyncPulls.PULL;
import static app.beverageinventory.api.sync.SyncPulls.currentCursor;
import static app.beverageinventory.api.sync.SyncPulls.pull;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The request of GET /sync/pull (#58): the payload version, the opaque
 * cursor and the access token. A refused request is problem details.
 */
@QuarkusTest
class SyncPullRequestIT {

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;
    private SyncRows rows;
    private SyncActors actors;

    @BeforeEach
    void open() throws SQLException {
        users = TestUsers.open(dataSource, hashes);
        rows = new SyncRows(dataSource);
        actors = SyncActors.create(users);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
        users.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-cursor", "MToy", "djEuMS4y=", "djIuMS4y", "%20"})
    void aCursorTheServerDidNotIssueIsABadRequest(String since) {
        JsonPath problem = assertProblem(pull(actors.staffToken(), since), 400, "Bad Request", PULL);

        assertThat(problem.getString("detail")).contains("cursor");
    }

    @Test
    void anEmptyCursorIsABadRequest() {
        // The URL is written out, so the empty value is surely sent.
        assertProblem(given().auth().oauth2(actors.staffToken()).urlEncodingEnabled(false)
                .when().get(PULL + "?version=v2&since="), 400, "Bad Request", PULL);
    }

    @Test
    void aMissingVersionIsABadRequest() {
        JsonPath problem = assertProblem(given().auth().oauth2(actors.staffToken()).when().get(PULL),
                400, "Bad Request", PULL);

        assertThat(problem.getList("errors.field")).containsExactly("version");
    }

    /** v1 named the supplier of a count and the name of a user (#118). No released build reads it. */
    @ParameterizedTest
    @ValueSource(strings = {"v1", "v3"})
    void aVersionTheServerDoesNotHaveIsABadRequest(String version) {
        JsonPath problem = assertProblem(given().auth().oauth2(actors.staffToken()).queryParam("version", version)
                .when().get(PULL), 400, "Bad Request", PULL);

        assertThat(problem.getList("errors.field")).containsExactly("version");
    }

    @Test
    void aPullNeedsAnAccessToken() {
        assertProblem(given().queryParam("version", "v2").when().get(PULL), 401, "Unauthorized", PULL);
    }

    @Test
    void theManagerPullsToo() {
        pull(actors.managerToken(), null).then().statusCode(200);
    }

    @Test
    void aPullLogsOneLineWithTheUserIdAndNoPersonalData() {
        String since = currentCursor(actors.staffToken());
        push(actors.managerToken(), List.of(supplier(rows.newSupplier(), "Distribuidora Sigilosa", now(), null)))
                .then().statusCode(200);

        List<CapturedLogs.Line> lines;
        try (CapturedLogs logs = CapturedLogs.install()) {
            pull(actors.staffToken(), since).then().statusCode(200);
            lines = logs.lines();
        }

        UUID staff = actors.staff();
        List<String> pullLines = lines.stream().map(CapturedLogs.Line::message)
                .filter(message -> message.startsWith("Sync pull")).toList();
        assertThat(pullLines).containsExactly("Sync pull by user " + staff + ": 1 changes, more pages: false");
        assertThat(lines).extracting(CapturedLogs.Line::message)
                .noneMatch(message -> message.contains("Sigilosa") || message.contains("99999"));
    }
}
