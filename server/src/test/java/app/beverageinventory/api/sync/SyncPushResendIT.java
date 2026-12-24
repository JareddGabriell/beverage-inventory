package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.count;
import static app.beverageinventory.api.sync.SyncRequests.line;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.product;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Instant;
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
 * Idempotency of POST /sync/push (#57, offline-sync.md): resending a batch,
 * completely, partially or twice at the same time, never duplicates or
 * changes data that was already applied.
 */
@QuarkusTest
class SyncPushResendIT {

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
    void aFullResendIsAllDuplicatesAndRewritesNothing() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        UUID count = rows.newCount();
        List<Map<String, Object>> batch = batch(supplier, product, count, now());
        push(actors.managerToken(), batch).then().statusCode(200);
        Map<String, Object> supplierRow = rows.row("supplier", supplier);
        Map<String, Object> productRow = rows.row("product", product);
        Map<String, Object> countRow = rows.row("stock_count", count);

        Response response = push(actors.managerToken(), batch);

        assertThat(results(response)).containsExactly("duplicate", "duplicate", "duplicate");
        assertThat(response.jsonPath().getList("results.reason")).containsOnly("ALREADY_APPLIED");
        // change_seq moves on every write: equal rows were not rewritten.
        assertThat(rows.row("supplier", supplier)).isEqualTo(supplierRow);
        assertThat(rows.row("product", product)).isEqualTo(productRow);
        assertThat(rows.row("stock_count", count)).isEqualTo(countRow);
        assertThat(rows.lines(count)).hasSize(1);
    }

    @Test
    void aPartialResendAppliesOnlyWhatIsNew() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        UUID count = rows.newCount();
        Instant at = now();
        List<Map<String, Object>> first = batch(supplier, product, count, at);
        push(actors.managerToken(), first).then().statusCode(200);
        UUID newSupplier = rows.newSupplier();

        // The response to the first batch was lost after its first item was
        // acknowledged: the device sends the rest again, with a new change.
        Response response = push(actors.managerToken(),
                List.of(first.get(1), first.get(2), supplier(newSupplier, "Nova Distribuidora", now(), null)));

        assertThat(results(response)).containsExactly("duplicate", "duplicate", "applied");
        assertThat(rows.rowsWithId("supplier", newSupplier)).isOne();
        assertThat(rows.lines(count)).hasSize(1);
    }

    @Test
    void theSameBatchSentTwiceAtTheSameTimeIsAppliedOnce() throws Exception {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        UUID count = rows.newCount();
        List<Map<String, Object>> batch = batch(supplier, product, count, now());
        CountDownLatch ready = new CountDownLatch(2);
        Callable<List<String>> send = () -> {
            ready.countDown();
            ready.await();
            return results(push(actors.managerToken(), batch));
        };

        List<List<String>> responses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            for (Future<List<String>> result : pool.invokeAll(List.of(send, send), 60, TimeUnit.SECONDS)) {
                responses.add(result.get());
            }
        }

        for (int item = 0; item < batch.size(); item++) {
            int index = item;
            assertThat(responses).extracting(results -> results.get(index))
                    .as("results of item %d", item).containsExactlyInAnyOrder("applied", "duplicate");
        }
        assertThat(rows.rowsWithId("supplier", supplier)).isOne();
        assertThat(rows.rowsWithId("product", product)).isOne();
        assertThat(rows.rowsWithId("stock_count", count)).isOne();
        assertThat(rows.lines(count)).hasSize(1);
    }

    private List<Map<String, Object>> batch(UUID supplier, UUID product, UUID count, Instant at) {
        return List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at),
                count(count, supplier, actors.manager(), at, List.of(line(UUID.randomUUID(), product, 6))));
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }
}
