package app.beverageinventory.api.sync;

import static app.beverageinventory.api.http.ProblemAssertions.assertProblem;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The envelope of POST /sync/push (#57): a signed-in user, the payload
 * version v2, and at most 200 items. These refuse the whole request; every
 * other problem is the result of one item.
 */
@QuarkusTest
class SyncPushRequestIT {

    private static final int MAX_ITEMS = 200;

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

    @Test
    void aPushNeedsAnAccessToken() {
        Response response = given().contentType(ContentType.JSON).body("{\"version\": \"v2\", \"items\": []}")
                .when().post(SyncRequests.PUSH);

        assertProblem(response, 401, "Unauthorized", SyncRequests.PUSH);
    }

    @ParameterizedTest
    @ValueSource(strings = {"v1", "v3"})
    void anotherVersionIsRefused(String version) {
        JsonPath problem = assertProblem(push(actors.managerToken(), version, List.of()), 400, "Bad Request",
                SyncRequests.PUSH);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("version");
    }

    @Test
    void moreThanTwoHundredItemsAreRefused() {
        List<Map<String, Object>> items = new ArrayList<>();
        for (int i = 0; i <= MAX_ITEMS; i++) {
            items.add(supplier(UUID.randomUUID(), "Distribuidora Teste", now(), null));
        }

        JsonPath problem = assertProblem(push(actors.managerToken(), items), 400, "Bad Request", SyncRequests.PUSH);

        assertThat(problem.getList("errors.field", String.class)).containsExactly("items");
    }

    @Test
    void anEmptyBatchHasNoResults() {
        Response response = push(actors.staffToken(), List.of());

        response.then().statusCode(200);
        assertThat(response.jsonPath().getString("version")).isEqualTo("v2");
        assertThat(response.jsonPath().getList("results")).isEmpty();
    }
}
