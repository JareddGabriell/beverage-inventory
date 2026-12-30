package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.count;
import static app.beverageinventory.api.sync.SyncRequests.line;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.order;
import static app.beverageinventory.api.sync.SyncRequests.orderLine;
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
 * Orders through POST /sync/push (#133): the order of one supplier, made from
 * a count and kept as it left. Only the manager orders, and a stored order
 * never changes.
 */
@QuarkusTest
class SyncPushOrdersIT {

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;
    private SyncRows rows;
    private SyncActors actors;
    private UUID supplier;
    private UUID product;
    private UUID count;

    @BeforeEach
    void open() throws SQLException {
        users = TestUsers.open(dataSource, hashes);
        rows = new SyncRows(dataSource);
        actors = SyncActors.create(users);
        supplier = rows.newSupplier();
        product = rows.newProduct();
        count = rows.newCount();
        Instant at = now().minusSeconds(600);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at),
                count(count, actors.staff(), at, List.of(line(UUID.randomUUID(), product, 9)))))
                .then().statusCode(200);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
        users.close();
    }

    @Test
    void theOrderOfTheManagerIsKeptAsItLeft() throws SQLException {
        UUID order = UUID.randomUUID();
        Instant orderedAt = now().minusSeconds(5);

        Response response = push(actors.managerToken(), List.of(order(order, count, supplier, actors.manager(),
                orderedAt, List.of(orderLine(product, 2, "BUNDLE", 12)))));

        assertThat(results(response)).containsExactly("applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("ORDER");
        assertThat(response.jsonPath().getList("results.id")).containsExactly(order.toString());
        assertThat(rows.row("supplier_order", order)).containsEntry("stock_count_id", count)
                .containsEntry("supplier_id", supplier).containsEntry("author_id", actors.manager())
                .containsEntry("sender_id", actors.manager()).containsEntry("ordered_at", orderedAt)
                .containsEntry("message", "Pedido secreto\n• Refrigerante Teste: 2 fardos (24 un)\nObrigado!");
        assertThat(rows.orderLines(order)).containsExactly(product + "|2|BUNDLE|12");
    }

    @Test
    void staffCannotOrderNorSendTheOrderOfTheManager() throws SQLException {
        UUID own = UUID.randomUUID();
        UUID ofTheManager = UUID.randomUUID();
        List<Map<String, Object>> lines = List.of(orderLine(product, 2, "BUNDLE", 12));

        Response response = push(actors.staffToken(), List.of(
                order(own, count, supplier, actors.staff(), now(), lines),
                order(ofTheManager, count, supplier, actors.manager(), now(), lines)));

        assertThat(results(response)).containsExactly("forbidden", "forbidden");
        assertThat(reasons(response)).containsOnly("STAFF_CANNOT_ORDER");
        assertThat(rows.rowsWithId("supplier_order", own)).isZero();
        assertThat(rows.rowsWithId("supplier_order", ofTheManager)).isZero();
    }

    /** The manager's session cannot turn an order of staff into a valid one. */
    @Test
    void anOrderMadeByStaffIsForbiddenWhoeverSendsIt() {
        Response response = push(actors.managerToken(), List.of(order(UUID.randomUUID(), count, supplier,
                actors.staff(), now(), List.of(orderLine(product, 2, "BUNDLE", 12)))));

        assertThat(results(response)).containsExactly("forbidden");
        assertThat(reasons(response)).containsExactly("STAFF_CANNOT_ORDER");
    }

    @Test
    void anOrderAppliesAfterTheCountOfItsBatch() {
        UUID newCount = rows.newCount();
        List<Map<String, Object>> lines = List.of(orderLine(product, 1, "BUNDLE", 12));

        Response response = push(actors.managerToken(), List.of(
                order(UUID.randomUUID(), newCount, supplier, actors.manager(), now(), lines),
                order(UUID.randomUUID(), UUID.randomUUID(), supplier, actors.manager(), now(), lines),
                count(newCount, actors.manager(), now(), List.of(line(UUID.randomUUID(), product, 4)))));

        assertThat(results(response)).containsExactly("applied", "invalid", "applied");
        assertThat(reasons(response)).containsExactly(null, "UNKNOWN_COUNT", null);
    }

    @Test
    void anOrderThatBreaksARuleIsInvalidWithItsReason() {
        List<Map<String, Object>> lines = List.of(orderLine(product, 1, "BUNDLE", 12));
        Map<String, Object> valid = order(UUID.randomUUID(), count, supplier, actors.manager(), now(), lines);

        Response response = push(actors.managerToken(), List.of(
                with(valid, "supplierId", UUID.randomUUID().toString()),
                with(valid, "items", List.of(orderLine(UUID.randomUUID(), 1, "BUNDLE", 12))),
                with(valid, "items", List.of()),
                with(valid, "items", List.of(orderLine(product, 0, "BUNDLE", 12))),
                with(valid, "items", List.of(orderLine(product, 1, "UNIT", 12))),
                with(valid, "items", List.of(orderLine(product, 1, "PALLET", 12))),
                with(valid, "items", List.of(lines.getFirst(), lines.getFirst())),
                with(valid, "message", " "),
                with(valid, "message", null),
                with(valid, "orderedAt", now().plus(Duration.ofMinutes(6)).toString())));

        assertThat(results(response)).containsOnly("invalid");
        assertThat(reasons(response)).containsExactly("UNKNOWN_SUPPLIER", "UNKNOWN_PRODUCT", "NO_ITEMS",
                "PACKAGES_BELOW_ONE", "UNIT_HOLDS_ONE", "MALFORMED_ITEM", "PRODUCT_REPEATED", "TEXT_REQUIRED",
                "TEXT_REQUIRED", "ORDERED_AT_IN_FUTURE");
    }

    @Test
    void anOrderFromASupplierDeletedSinceIsAccepted() {
        Instant deleted = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", deleted, deleted)))
                .then().statusCode(200);

        Response response = push(actors.managerToken(), List.of(order(UUID.randomUUID(), count, supplier,
                actors.manager(), deleted.minusSeconds(60), List.of(orderLine(product, 2, "BUNDLE", 12)))));

        assertThat(results(response)).containsExactly("applied");
    }

    /** The answer to the first push was lost, and a newer order arrived before the resend. */
    @Test
    void aResendAfterALaterOrderIsADuplicateAndChangesNothing() throws SQLException {
        UUID first = UUID.randomUUID();
        UUID later = UUID.randomUUID();
        List<Map<String, Object>> batch = List.of(order(first, count, supplier, actors.manager(),
                now().minusSeconds(90), List.of(orderLine(product, 2, "BUNDLE", 12))));
        push(actors.managerToken(), batch).then().statusCode(200);
        Map<String, Object> stored = rows.row("supplier_order", first);
        push(actors.managerToken(), List.of(order(later, count, supplier, actors.manager(), now(),
                List.of(orderLine(product, 3, "BUNDLE", 12))))).then().statusCode(200);

        Response resend = push(actors.managerToken(), batch);
        Response changed = push(actors.managerToken(), List.of(order(first, count, supplier, actors.manager(), now(),
                List.of(orderLine(product, 50, "BUNDLE", 12)))));

        assertThat(results(resend)).containsExactly("duplicate");
        assertThat(results(changed)).containsExactly("duplicate");
        // change_seq moves on every write: an equal row was not rewritten.
        assertThat(rows.row("supplier_order", first)).isEqualTo(stored);
        assertThat(rows.orderLines(first)).containsExactly(product + "|2|BUNDLE|12");
        assertThat(rows.orderLines(later)).containsExactly(product + "|3|BUNDLE|12");
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }

    private static List<String> reasons(Response response) {
        return response.jsonPath().getList("results.reason", String.class);
    }
}
