package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.count;
import static app.beverageinventory.api.sync.SyncRequests.line;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.product;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.api.http.CapturedLogs;
import app.beverageinventory.api.http.ProblemAssertions;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The log of POST /sync/push (#57, observability.md): one INFO line per
 * batch, with the request id, the sender's public id and the count of each
 * result, and no name, note or phone number from the payload.
 */
@QuarkusTest
class SyncPushLogsIT {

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
    void oneInfoLinePerBatchWithTheCountOfEachResultAndNoPersonalData() {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant at = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at))).then().statusCode(200);

        List<CapturedLogs.Line> lines;
        Response response;
        try (CapturedLogs logs = CapturedLogs.install()) {
            response = push(actors.staffToken(), List.of(
                    supplier(supplier, "Distribuidora Editada", now(), null),
                    product(product, supplier, "Refrigerante Teste", at),
                    count(rows.newCount(), supplier, actors.staff(), now(), List.of(line(UUID.randomUUID(), product, 3))),
                    count(rows.newCount(), supplier, actors.staff(), now().plus(Duration.ofMinutes(10)),
                            List.of(line(UUID.randomUUID(), product, 3)))));
            response.then().statusCode(200);
            lines = logs.lines();
        }

        String requestId = response.header(ProblemAssertions.REQUEST_ID);
        assertThat(lines).filteredOn(line -> line.message().startsWith("Sync push"))
                .singleElement()
                .satisfies(line -> {
                    assertThat(line.level()).isEqualTo("INFO");
                    assertThat(line.requestId()).isEqualTo(requestId);
                    assertThat(line.message()).isEqualTo("Sync push by user " + actors.staff()
                            + ": 4 items, 1 applied, 0 duplicate, 0 stale, 2 forbidden, 1 invalid");
                });
        for (String personal : List.of("Distribuidora", "Refrigerante", "99999", "terças", "amassadas")) {
            assertThat(lines).allSatisfy(line -> assertThat(line.message() + line.thrownText()).doesNotContain(personal));
        }
    }
}
