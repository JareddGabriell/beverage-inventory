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
                List.of(count(count, supplier, actors.otherStaff(), countedAt, List.of(line(UUID.randomUUID(), product, 9)))));

        assertThat(results(response)).containsExactly("applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("COUNT");
        assertThat(response.jsonPath().getList("results.id")).containsExactly(count.toString());
        Map<String, Object> stored = rows.row("stock_count", count);
        assertThat(stored).containsEntry("supplier_id", supplier).containsEntry("author_id", actors.otherStaff())
                .containsEntry("sender_id", actors.staff()).containsEntry("counted_at", countedAt);
        assertThat(rows.lines(count)).containsExactly(Map.entry(product, 9));
    }

    @Test
    void aCountAndItsNewProductInTheSameBatchBothApply() throws SQLException {
        UUID newProduct = rows.newProduct();
        UUID count = rows.newCount();

        // The count comes first in the batch; the server applies the product before it.
        Response response = push(actors.managerToken(), List.of(
                count(count, supplier, actors.manager(), now(), List.of(line(UUID.randomUUID(), newProduct, 4))),
                product(newProduct, supplier, "Água Teste", now())));

        assertThat(results(response)).containsExactly("applied", "applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("COUNT", "PRODUCT");
        assertThat(rows.lines(count)).containsExactly(Map.entry(newProduct, 4));
    }

    @Test
    void aCountIsNeverOverwritten() throws SQLException {
        UUID count = rows.newCount();
        UUID line = UUID.randomUUID();
        push(actors.staffToken(), List.of(count(count, supplier, actors.staff(), now(), List.of(line(line, product, 5)))))
                .then().statusCode(200);

        Response response = push(actors.staffToken(),
                List.of(count(count, supplier, actors.staff(), now(), List.of(line(line, product, 50)))));

        assertThat(results(response)).containsExactly("duplicate");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("ALREADY_APPLIED");
        assertThat(rows.lines(count)).containsExactly(Map.entry(product, 5));
    }

    @Test
    void anAuthorWhoIsNotAUserIsInvalid() throws SQLException {
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(),
                List.of(count(count, supplier, UUID.randomUUID(), now(), List.of(line(UUID.randomUUID(), product, 1)))));

        assertThat(results(response)).containsExactly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("UNKNOWN_AUTHOR");
        assertThat(rows.rowsWithId("stock_count", count)).isZero();
    }

    @Test
    void aCountThatBreaksARuleIsInvalidWithItsReason() throws SQLException {
        UUID otherSupplier = rows.newSupplier();
        UUID otherProduct = rows.newProduct();
        push(actors.managerToken(), List.of(supplier(otherSupplier, "Outra Distribuidora", now(), null),
                product(otherProduct, otherSupplier, "Cerveja Teste", now()))).then().statusCode(200);
        UUID author = actors.staff();

        Response response = push(actors.staffToken(), List.of(
                count(rows.newCount(), UUID.randomUUID(), author, now(), List.of(line(UUID.randomUUID(), product, 1))),
                count(rows.newCount(), supplier, author, now(), List.of(line(UUID.randomUUID(), UUID.randomUUID(), 1))),
                count(rows.newCount(), supplier, author, now(), List.of(line(UUID.randomUUID(), otherProduct, 1))),
                count(rows.newCount(), supplier, author, now(), List.of()),
                count(rows.newCount(), supplier, author, now().plus(Duration.ofMinutes(6)),
                        List.of(line(UUID.randomUUID(), product, 1))),
                count(rows.newCount(), supplier, author, now(), List.of(line(UUID.randomUUID(), product, -1)))));

        assertThat(results(response)).containsOnly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("UNKNOWN_SUPPLIER",
                "UNKNOWN_PRODUCT", "PRODUCT_OF_ANOTHER_SUPPLIER", "NO_ITEMS", "COUNTED_AT_IN_FUTURE",
                "QUANTITY_NEGATIVE");
    }

    @Test
    void aCountOfASupplierAndProductDeletedSinceIsStillAccepted() throws SQLException {
        Instant deleted = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", deleted, deleted)))
                .then().statusCode(200);
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(), List.of(count(count, supplier, actors.staff(),
                deleted.minusSeconds(60), List.of(line(UUID.randomUUID(), product, 3)))));

        assertThat(results(response)).containsExactly("applied");
    }

    @Test
    void aLineIdOfAnotherCountIsInvalid() throws SQLException {
        UUID line = UUID.randomUUID();
        push(actors.staffToken(), List.of(count(rows.newCount(), supplier, actors.staff(), now(),
                List.of(line(line, product, 2))))).then().statusCode(200);
        UUID second = rows.newCount();

        Response response = push(actors.staffToken(),
                List.of(count(second, supplier, actors.staff(), now(), List.of(line(line, product, 3)))));

        assertThat(results(response)).containsExactly("invalid");
        assertThat(response.jsonPath().getList("results.reason")).containsExactly("ITEM_ID_IN_USE");
        assertThat(rows.rowsWithId("stock_count", second)).isZero();
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }
}
