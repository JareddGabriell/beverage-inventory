package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.settings;
import static app.beverageinventory.api.sync.SyncRequests.with;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.domain.RestaurantSettings;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The settings of the restaurant through POST /sync/push (#133): one record,
 * changed by the manager only, last-write-wins like the catalog.
 */
@QuarkusTest
class SyncPushSettingsIT {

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
    void theManagerSetsAndChangesTheHeader() throws SQLException {
        Instant first = now().minusSeconds(60);

        assertThat(results(push(actors.managerToken(), List.of(settings("Olá!", first))))).containsExactly("applied");
        assertThat(stored()).containsEntry("order_header", "Olá!").containsEntry("updated_at", first);

        Response response = push(actors.managerToken(), List.of(settings("Bom dia! 50% gelado", now())));

        assertThat(results(response)).containsExactly("applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("SETTINGS");
        assertThat(response.jsonPath().getList("results.id")).containsExactly(RestaurantSettings.ID.toString());
        assertThat(stored()).containsEntry("order_header", "Bom dia! 50% gelado");
    }

    @Test
    void staffCannotChangeTheSettings() throws SQLException {
        Response response = push(actors.staffToken(), List.of(settings("Olá!", now())));

        assertThat(results(response)).containsExactly("forbidden");
        assertThat(reasons(response)).containsExactly("STAFF_CANNOT_CHANGE_SETTINGS");
        assertThat(stored()).isEmpty();
    }

    /** Two phones of the manager: the older change arrives last, and the newer one is sent again. */
    @Test
    void anOlderChangeThatArrivesLateIsStaleAndAResendIsADuplicate() throws SQLException {
        List<Map<String, Object>> newer = List.of(settings("O mais novo", now().minusSeconds(10)));
        push(actors.managerToken(), newer).then().statusCode(200);
        Map<String, Object> stored = stored();

        Response late = push(actors.managerToken(), List.of(settings("O mais velho", now().minusSeconds(60))));
        Response resend = push(actors.managerToken(), newer);

        assertThat(results(late)).containsExactly("stale");
        assertThat(reasons(late)).containsExactly("OLDER_THAN_STORED");
        assertThat(results(resend)).containsExactly("duplicate");
        assertThat(stored()).isEqualTo(stored);
    }

    @Test
    void aHeaderThatBreaksARuleIsInvalidWithItsReason() throws SQLException {
        Response response = push(actors.managerToken(), List.of(
                settings(" \n", now()),
                settings("a".repeat(501), now()),
                settings("Olá!", now().plus(Duration.ofMinutes(6))),
                with(settings("Olá!", now()), "id", UUID.randomUUID().toString())));

        assertThat(results(response)).containsOnly("invalid");
        assertThat(reasons(response)).containsExactly("TEXT_REQUIRED", "TEXT_TOO_LONG", "UPDATED_AT_IN_FUTURE",
                "MALFORMED_ITEM");
        assertThat(stored()).isEmpty();
    }

    @Test
    void theLongestHeaderIsAccepted() {
        assertThat(results(push(actors.managerToken(), List.of(settings("a".repeat(500), now())))))
                .containsExactly("applied");
    }

    private Map<String, Object> stored() throws SQLException {
        return rows.row("restaurant_settings", RestaurantSettings.ID);
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }

    private static List<String> reasons(Response response) {
        return response.jsonPath().getList("results.reason", String.class);
    }
}
