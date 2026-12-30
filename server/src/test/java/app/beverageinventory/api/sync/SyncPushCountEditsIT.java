package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.count;
import static app.beverageinventory.api.sync.SyncRequests.countEdit;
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
 * Edits of a count through POST /sync/push (#133): append-only records, by the
 * author of the count or the manager, sent by who made them or by the
 * manager. The count itself never changes.
 */
@QuarkusTest
class SyncPushCountEditsIT {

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
    void theAuthorOfTheCountEditsItAndTheCountStaysAsItWas() throws SQLException {
        Map<String, Object> stored = rows.row("stock_count", count);
        UUID edit = UUID.randomUUID();
        Instant editedAt = now().minusSeconds(10);

        Response response = push(actors.staffToken(),
                List.of(countEdit(edit, count, product, actors.staff(), 9, 12, editedAt)));

        assertThat(results(response)).containsExactly("applied");
        assertThat(response.jsonPath().getList("results.type")).containsExactly("COUNT_EDIT");
        assertThat(response.jsonPath().getList("results.id")).containsExactly(edit.toString());
        assertThat(rows.row("stock_count_edit", edit)).containsEntry("stock_count_id", count)
                .containsEntry("product_id", product).containsEntry("author_id", actors.staff())
                .containsEntry("sender_id", actors.staff()).containsEntry("old_quantity", 9)
                .containsEntry("new_quantity", 12).containsEntry("edited_at", editedAt);
        assertThat(rows.row("stock_count", count)).isEqualTo(stored);
        assertThat(rows.lines(count)).containsExactly(Map.entry(product, 9));
    }

    @Test
    void theManagerEditsTheCountOfSomeoneElse() throws SQLException {
        UUID edit = UUID.randomUUID();

        Response response = push(actors.managerToken(),
                List.of(countEdit(edit, count, product, actors.manager(), 9, 0, now())));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("stock_count_edit", edit)).containsEntry("author_id", actors.manager());
    }

    @Test
    void anEditAddsAProductThatTheCountDidNotHave() throws SQLException {
        UUID added = rows.newProduct();
        push(actors.managerToken(), List.of(product(added, supplier, "Água Teste", now()))).then().statusCode(200);
        UUID edit = UUID.randomUUID();

        Response response = push(actors.staffToken(),
                List.of(countEdit(edit, count, added, actors.staff(), null, 4, now())));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("stock_count_edit", edit)).containsEntry("old_quantity", null);
    }

    @Test
    void otherStaffCannotEditTheCount() throws SQLException {
        UUID edit = UUID.randomUUID();

        Response response = push(actors.otherStaffToken(),
                List.of(countEdit(edit, count, product, actors.otherStaff(), 9, 1, now())));

        assertThat(results(response)).containsExactly("forbidden");
        assertThat(reasons(response)).containsExactly("ONLY_AUTHOR_OR_MANAGER_EDITS");
        assertThat(rows.rowsWithId("stock_count_edit", edit)).isZero();
    }

    /** Not even in the name of the author: the permission comes from the token. */
    @Test
    void staffCannotSendTheEditOfSomeoneElse() throws SQLException {
        UUID ofTheAuthor = UUID.randomUUID();
        UUID ofTheManager = UUID.randomUUID();

        Response byOther = push(actors.otherStaffToken(),
                List.of(countEdit(ofTheAuthor, count, product, actors.staff(), 9, 1, now())));
        Response byTheAuthor = push(actors.staffToken(),
                List.of(countEdit(ofTheManager, count, product, actors.manager(), 9, 1, now())));

        assertThat(results(byOther)).containsExactly("forbidden");
        assertThat(reasons(byOther)).containsExactly("SENT_BY_SOMEONE_ELSE");
        assertThat(results(byTheAuthor)).containsExactly("forbidden");
        assertThat(reasons(byTheAuthor)).containsExactly("SENT_BY_SOMEONE_ELSE");
        assertThat(rows.rowsWithId("stock_count_edit", ofTheAuthor)).isZero();
        assertThat(rows.rowsWithId("stock_count_edit", ofTheManager)).isZero();
    }

    /** The phone of the author may be the one where the manager signs in next. */
    @Test
    void theManagerSendsTheEditOfTheAuthor() throws SQLException {
        UUID edit = UUID.randomUUID();

        Response response = push(actors.managerToken(),
                List.of(countEdit(edit, count, product, actors.staff(), 9, 8, now())));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("stock_count_edit", edit)).containsEntry("author_id", actors.staff())
                .containsEntry("sender_id", actors.manager());
    }

    /** A refused edit does not stop the batch, and an edit may come before its count and product in it. */
    @Test
    void anEditAppliesAfterTheCountAndTheProductOfItsBatch() throws SQLException {
        UUID newProduct = rows.newProduct();
        UUID newCount = rows.newCount();
        UUID edit = UUID.randomUUID();

        Response response = push(actors.managerToken(), List.of(
                countEdit(edit, newCount, newProduct, actors.manager(), 4, 5, now()),
                countEdit(UUID.randomUUID(), UUID.randomUUID(), newProduct, actors.manager(), 4, 5, now()),
                count(newCount, actors.manager(), now(), List.of(line(UUID.randomUUID(), newProduct, 4))),
                product(newProduct, supplier, "Água Teste", now())));

        assertThat(results(response)).containsExactly("applied", "invalid", "applied", "applied");
        assertThat(reasons(response)).containsExactly(null, "UNKNOWN_COUNT", null, null);
        assertThat(rows.rowsWithId("stock_count_edit", edit)).isOne();
    }

    @Test
    void anEditThatBreaksARuleIsInvalidWithItsReason() {
        UUID author = actors.staff();

        Response response = push(actors.staffToken(), List.of(
                countEdit(UUID.randomUUID(), count, UUID.randomUUID(), author, 9, 1, now()),
                countEdit(UUID.randomUUID(), count, product, author, 9, -1, now()),
                countEdit(UUID.randomUUID(), count, product, author, -1, 1, now()),
                countEdit(UUID.randomUUID(), count, product, author, 9, 1, now().plus(Duration.ofMinutes(6))),
                countEdit(UUID.randomUUID(), count, product, UUID.randomUUID(), 9, 1, now()),
                with(countEdit(UUID.randomUUID(), count, product, author, 9, 1, now()), "newQuantity", null)));

        assertThat(results(response)).containsOnly("invalid");
        assertThat(reasons(response)).containsExactly("UNKNOWN_PRODUCT", "QUANTITY_NEGATIVE", "QUANTITY_NEGATIVE",
                "EDITED_AT_IN_FUTURE", "UNKNOWN_AUTHOR", "MALFORMED_ITEM");
    }

    @Test
    void anEditOfAProductDeletedSinceIsAccepted() {
        Instant deleted = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", deleted, deleted)))
                .then().statusCode(200);

        Response response = push(actors.staffToken(),
                List.of(countEdit(UUID.randomUUID(), count, product, actors.staff(), 9, 1, now())));

        assertThat(results(response)).containsExactly("applied");
    }

    /**
     * The answer to the first push was lost, and the edit of another phone,
     * made earlier, arrived before the resend. Both stay, as they were made.
     */
    @Test
    void aResendAfterAnotherEditIsADuplicateAndBothEditsStay() throws SQLException {
        UUID newer = UUID.randomUUID();
        UUID older = UUID.randomUUID();
        List<Map<String, Object>> first = List.of(
                countEdit(newer, count, product, actors.staff(), 9, 12, now().minusSeconds(10)));
        push(actors.staffToken(), first).then().statusCode(200);
        Map<String, Object> stored = rows.row("stock_count_edit", newer);
        Response late = push(actors.managerToken(),
                List.of(countEdit(older, count, product, actors.manager(), 9, 5, now().minusSeconds(90))));

        Response resend = push(actors.staffToken(), first);
        Response changed = push(actors.staffToken(),
                List.of(countEdit(newer, count, product, actors.staff(), 9, 99, now())));

        assertThat(results(late)).containsExactly("applied");
        assertThat(results(resend)).containsExactly("duplicate");
        assertThat(results(changed)).containsExactly("duplicate");
        assertThat(reasons(changed)).containsExactly("ALREADY_APPLIED");
        // change_seq moves on every write: an equal row was not rewritten.
        assertThat(rows.row("stock_count_edit", newer)).isEqualTo(stored);
        assertThat(rows.row("stock_count_edit", older)).containsEntry("new_quantity", 5);
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }

    private static List<String> reasons(Response response) {
        return response.jsonPath().getList("results.reason", String.class);
    }
}
