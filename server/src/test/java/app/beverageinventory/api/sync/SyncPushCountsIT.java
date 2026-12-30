package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.count;
import static app.beverageinventory.api.sync.SyncRequests.line;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.product;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static app.beverageinventory.api.sync.SyncRequests.with;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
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
 * Counts through POST /sync/push (#57): insert-only, attributed to the author
 * in the payload, who must exist, and to the sender of the token. Within a
 * batch the catalog is applied before the counts, and the results keep the
 * order of the items.
 */
@QuarkusTest
class SyncPushCountsIT {

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;
    private SyncRows rows;
    private SyncActors actors;
    private UUID supplier;
    private UUID product;

    @BeforeEach
    void open() throws SQLException {
        users = TestUsers.open(dataSource, hashes);
        rows = new SyncRows(dataSource);
        actors = SyncActors.create(users);
        supplier = rows.newSupplier();
        product = rows.newProduct();
        Instant at = now().minusSeconds(600);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at))).then().statusCode(200);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
        users.close();
    }

    @Test
    void aCountRecordsItsAuthorFromThePayloadAndItsSenderFromTheToken() throws SQLException {
        UUID count = rows.newCount();
        Instant countedAt = now().minusSeconds(30);

        Response response = push(actors.staffToken(),
                List.of(count(count, actors.otherStaff(), countedAt, List.of(line(UUID.randomUUID(), product, 9)))));

        assertThat(results(response)).containsExactly("applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("COUNT");
        assertThat(response.jsonPath().getList("results.id")).containsExactly(count.toString());
        Map<String, Object> stored = rows.row("stock_count", count);
        assertThat(stored).containsEntry("supplier_id", null).containsEntry("author_id", actors.otherStaff())
                .containsEntry("sender_id", actors.staff()).containsEntry("counted_at", countedAt);
        assertThat(rows.lines(count)).containsExactly(Map.entry(product, 9));
    }

    @Test
    void aCountAndItsNewProductInTheSameBatchBothApply() throws SQLException {
        UUID newProduct = rows.newProduct();
        UUID count = rows.newCount();

        // The count comes first in the batch; the server applies the product before it.
        Response response = push(actors.managerToken(), List.of(
                count(count, actors.manager(), now(), List.of(line(UUID.randomUUID(), newProduct, 4))),
                product(newProduct, supplier, "Água Teste", now())));

        assertThat(results(response)).containsExactly("applied", "applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("COUNT", "PRODUCT");
        assertThat(rows.lines(count)).containsExactly(Map.entry(newProduct, 4));
    }

    @Test
    void aCountIsNeverOverwritten() throws SQLException {
        UUID count = rows.newCount();
        UUID line = UUID.randomUUID();
        push(actors.staffToken(), List.of(count(count, actors.staff(), now(), List.of(line(line, product, 5)))))
                .then().statusCode(200);

        Response response = push(actors.staffToken(),
                List.of(count(count, actors.staff(), now(), List.of(line(line, product, 50)))));

        assertThat(results(response)).containsExactly("duplicate");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("ALREADY_APPLIED");
        assertThat(rows.lines(count)).containsExactly(Map.entry(product, 5));
    }

    @Test
    void anAuthorWhoIsNotAUserIsInvalid() throws SQLException {
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(),
                List.of(count(count, UUID.randomUUID(), now(), List.of(line(UUID.randomUUID(), product, 1)))));

        assertThat(results(response)).containsExactly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("UNKNOWN_AUTHOR");
        assertThat(rows.rowsWithId("stock_count", count)).isZero();
    }

    @Test
    void aCountThatBreaksARuleIsInvalidWithItsReason() throws SQLException {
        UUID author = actors.staff();

        Response response = push(actors.staffToken(), List.of(
                count(rows.newCount(), author, now(), List.of(line(UUID.randomUUID(), UUID.randomUUID(), 1))),
                count(rows.newCount(), author, now(), List.of()),
                count(rows.newCount(), author, now().plus(Duration.ofMinutes(6)),
                        List.of(line(UUID.randomUUID(), product, 1))),
                count(rows.newCount(), author, now(), List.of(line(UUID.randomUUID(), product, -1)))));

        assertThat(results(response)).containsOnly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("UNKNOWN_PRODUCT", "NO_ITEMS",
                "COUNTED_AT_IN_FUTURE", "QUANTITY_NEGATIVE");
    }

    /** A count is of the whole stock (#118). */
    @Test
    void aCountHasProductsOfSeveralSuppliers() throws SQLException {
        UUID otherProduct = productOfAnotherSupplier();
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(), List.of(count(count, actors.staff(), now(),
                List.of(line(UUID.randomUUID(), product, 9), line(UUID.randomUUID(), otherProduct, 4)))));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.lines(count)).containsOnly(Map.entry(product, 9), Map.entry(otherProduct, 4));
    }

    /** The answer to the first push was lost, and a newer count arrived before the resend. */
    @Test
    void aResendAfterALaterCountIsADuplicateAndChangesNothing() throws SQLException {
        UUID otherProduct = productOfAnotherSupplier();
        UUID count = rows.newCount();
        UUID later = rows.newCount();
        Instant countedAt = now().minusSeconds(120);
        List<Map<String, Object>> first = List.of(count(count, actors.staff(), countedAt,
                List.of(line(UUID.randomUUID(), product, 9), line(UUID.randomUUID(), otherProduct, 4))));
        push(actors.staffToken(), first).then().statusCode(200);
        Map<String, Object> stored = rows.row("stock_count", count);
        push(actors.managerToken(), List.of(count(later, actors.manager(), countedAt.plusSeconds(60),
                List.of(line(UUID.randomUUID(), product, 2))))).then().statusCode(200);

        Response response = push(actors.staffToken(), first);

        assertThat(results(response)).containsExactly("duplicate");
        // change_seq moves on every write: an equal row was not rewritten.
        assertThat(rows.row("stock_count", count)).isEqualTo(stored);
        assertThat(rows.lines(count)).containsOnly(Map.entry(product, 9), Map.entry(otherProduct, 4));
        assertThat(rows.lines(later)).containsExactly(Map.entry(product, 2));
    }

    /** A queue filled by a build that counted one supplier at a time (#118). */
    @Test
    void theSupplierOfACountQueuedByAnOlderBuildIsIgnored() throws SQLException {
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(), List.of(with(count(count, actors.staff(), now(),
                List.of(line(UUID.randomUUID(), product, 9))), "supplierId", UUID.randomUUID().toString())));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("stock_count", count)).containsEntry("supplier_id", null);
    }

    @Test
    void aCountOfASupplierAndProductDeletedSinceIsStillAccepted() throws SQLException {
        Instant deleted = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", deleted, deleted)))
                .then().statusCode(200);
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(), List.of(count(count, actors.staff(),
                deleted.minusSeconds(60), List.of(line(UUID.randomUUID(), product, 3)))));

        assertThat(results(response)).containsExactly("applied");
    }

    @Test
    void aLineIdOfAnotherCountIsInvalid() throws SQLException {
        UUID line = UUID.randomUUID();
        push(actors.staffToken(), List.of(count(rows.newCount(), actors.staff(), now(),
                List.of(line(line, product, 2))))).then().statusCode(200);
        UUID second = rows.newCount();

        Response response = push(actors.staffToken(),
                List.of(count(second, actors.staff(), now(), List.of(line(line, product, 3)))));

        assertThat(results(response)).containsExactly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("ITEM_ID_IN_USE");
        assertThat(rows.rowsWithId("stock_count", second)).isZero();
    }

    /** A count is a report with a start and an end (#133). */
    @Test
    void aCountKeepsItsStartAndItsEnd() throws SQLException {
        UUID count = rows.newCount();
        Instant ended = now().minusSeconds(30);
        Instant started = ended.minusSeconds(1200);

        Response response = push(actors.staffToken(), List.of(with(count(count, actors.staff(), ended,
                List.of(line(UUID.randomUUID(), product, 9))), "startedAt", started.toString())));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("stock_count", count)).containsEntry("started_at", started)
                .containsEntry("counted_at", ended);
    }

    /** A queue filled by a build from before the reports (#133). */
    @Test
    void aCountQueuedWithoutAStartIsAccepted() throws SQLException {
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(),
                List.of(count(count, actors.staff(), now(), List.of(line(UUID.randomUUID(), product, 9)))));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("stock_count", count)).containsEntry("started_at", null);
    }

    @Test
    void aCountThatStartsAfterItsEndIsInvalid() {
        Instant ended = now().minusSeconds(30);

        Response response = push(actors.staffToken(), List.of(with(count(rows.newCount(), actors.staff(), ended,
                List.of(line(UUID.randomUUID(), product, 9))), "startedAt", ended.plusMillis(1).toString())));

        assertThat(results(response)).containsExactly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("STARTED_AFTER_END");
    }

    private UUID productOfAnotherSupplier() {
        UUID otherSupplier = rows.newSupplier();
        UUID otherProduct = rows.newProduct();
        push(actors.managerToken(), List.of(supplier(otherSupplier, "Outra Distribuidora", now(), null),
                product(otherProduct, otherSupplier, "Cerveja Teste", now()))).then().statusCode(200);
        return otherProduct;
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }
}
