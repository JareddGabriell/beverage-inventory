package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncPulls.PAGE_SIZE;
import static app.beverageinventory.api.sync.SyncPulls.currentCursor;
import static app.beverageinventory.api.sync.SyncPulls.keys;
import static app.beverageinventory.api.sync.SyncPulls.last;
import static app.beverageinventory.api.sync.SyncPulls.page;
import static app.beverageinventory.api.sync.SyncPulls.pullAll;
import static app.beverageinventory.api.sync.SyncRequests.count;
import static app.beverageinventory.api.sync.SyncRequests.countEdit;
import static app.beverageinventory.api.sync.SyncRequests.line;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.order;
import static app.beverageinventory.api.sync.SyncRequests.orderLine;
import static app.beverageinventory.api.sync.SyncRequests.product;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.settings;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static app.beverageinventory.api.sync.SyncRequests.with;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.domain.RestaurantSettings;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * GET /sync/pull (#58, offline-sync.md): every change since the device's
 * cursor, suppliers, products, counts with their items and the user
 * directory, in change order and in pages of a limited size. Each test starts
 * from the cursor after every change already committed, so it sees only its
 * own changes.
 */
@QuarkusTest
class SyncPullIT {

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
    void aPullBringsTheCatalogAndTheCountsInChangeOrder() {
        String since = currentCursor(actors.staffToken());
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        UUID count = rows.newCount();
        UUID line = UUID.randomUUID();
        Instant at = now();
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at))).then().statusCode(200);
        push(actors.staffToken(), List.of(count(count, actors.otherStaff(), at,
                List.of(line(line, product, 6))))).then().statusCode(200);

        List<Map<String, Object>> changes = pullAll(actors.staffToken(), since).changes();

        assertThat(keys(changes)).containsExactly("SUPPLIER:" + supplier, "PRODUCT:" + product, "COUNT:" + count);
        assertThat(last(changes, "SUPPLIER", supplier)).containsAllEntriesOf(Map.of(
                "id", supplier.toString(), "name", "Distribuidora Teste", "whatsapp", "+55 67 99999-0000",
                "notes", "Entrega às terças", "updatedAt", at.toString()))
                .containsEntry("deletedAt", null)
                .hasSize(6);
        assertThat(last(changes, "PRODUCT", product)).containsAllEntriesOf(Map.of(
                "id", product.toString(), "supplierId", supplier.toString(), "name", "Refrigerante Teste",
                "description", "Lata 350 ml", "packageType", "BUNDLE", "unitsPerPackage", 12,
                "updatedAt", at.toString()))
                .containsEntry("deletedAt", null)
                .hasSize(8);
        Map<String, Object> pulledCount = last(changes, "COUNT", count);
        assertThat(pulledCount).containsAllEntriesOf(Map.of(
                "id", count.toString(),
                "authorId", actors.otherStaff().toString(), "countedAt", at.toString()))
                .containsEntry("startedAt", null)
                .hasSize(5);
        assertThat(pulledCount.get("items")).asInstanceOf(InstanceOfAssertFactories.LIST)
                .containsExactly(Map.of("id", line.toString(), "productId", product.toString(), "quantity", 6,
                        "note", "Duas latas amassadas"));
    }

    /** Every phone gets the reports with their edits and orders, staff included; the screens decide who sees them (#133). */
    @Test
    void aPullBringsTheEditsTheOrdersAndTheSettings() {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        UUID count = rows.newCount();
        Instant at = now();
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at))).then().statusCode(200);
        String since = currentCursor(actors.staffToken());
        UUID edit = UUID.randomUUID();
        UUID order = UUID.randomUUID();
        Instant started = at.minusSeconds(900);
        push(actors.managerToken(), List.of(
                order(order, count, supplier, actors.manager(), at, List.of(orderLine(product, 2, "BUNDLE", 12))),
                countEdit(edit, count, product, actors.manager(), null, 8, at),
                with(count(count, actors.staff(), at, List.of(line(UUID.randomUUID(), product, 6))), "startedAt",
                        started.toString()),
                settings("Bom dia!", at))).then().statusCode(200);

        List<Map<String, Object>> changes = pullAll(actors.staffToken(), since).changes();

        assertThat(keys(changes)).containsExactly("SETTINGS:" + RestaurantSettings.ID, "COUNT:" + count,
                "COUNT_EDIT:" + edit, "ORDER:" + order);
        assertThat(last(changes, "COUNT", count)).containsEntry("startedAt", started.toString());
        assertThat(last(changes, "COUNT_EDIT", edit)).containsAllEntriesOf(Map.of(
                "id", edit.toString(), "countId", count.toString(), "productId", product.toString(),
                "authorId", actors.manager().toString(), "newQuantity", 8, "editedAt", at.toString()))
                .containsEntry("oldQuantity", null)
                .hasSize(7);
        assertThat(last(changes, "ORDER", order)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "id", order.toString(), "countId", count.toString(), "supplierId", supplier.toString(),
                "authorId", actors.manager().toString(), "orderedAt", at.toString(),
                "message", "Pedido secreto\n• Refrigerante Teste: 2 fardos (24 un)\nObrigado!",
                "items", List.of(Map.of("productId", product.toString(), "packages", 2, "packageType", "BUNDLE",
                        "unitsPerPackage", 12))));
        assertThat(last(changes, "SETTINGS", RestaurantSettings.ID)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "id", RestaurantSettings.ID.toString(), "orderHeader", "Bom dia!", "updatedAt", at.toString()));
    }

    @Test
    void anEditComesAgainAfterTheChangesBeforeIt() {
        UUID first = rows.newSupplier();
        UUID second = rows.newSupplier();
        Instant at = now();
        push(actors.managerToken(), List.of(supplier(first, "Distribuidora Um", at, null),
                supplier(second, "Distribuidora Dois", at, null))).then().statusCode(200);
        String since = currentCursor(actors.staffToken());

        push(actors.managerToken(), List.of(supplier(first, "Distribuidora Renomeada", at.plusMillis(1), null)))
                .then().statusCode(200);

        List<Map<String, Object>> changes = pullAll(actors.staffToken(), since).changes();
        assertThat(keys(changes)).containsExactly("SUPPLIER:" + first);
        assertThat(last(changes, "SUPPLIER", first)).containsEntry("name", "Distribuidora Renomeada");
    }

    @Test
    void pagesHaveALimitedSizeAndFollowOneAnother() {
        String since = currentCursor(actors.staffToken());
        List<String> pushed = new ArrayList<>();
        List<Map<String, Object>> batch = new ArrayList<>();
        Instant at = now();
        for (int i = 0; i < 2 * PAGE_SIZE + 1; i++) {
            UUID supplier = rows.newSupplier();
            pushed.add("SUPPLIER:" + supplier);
            batch.add(supplier(supplier, "Distribuidora " + i, at, null));
        }
        push(actors.managerToken(), batch).then().statusCode(200);

        SyncPulls.Page first = page(actors.staffToken(), since);
        SyncPulls.Page second = page(actors.staffToken(), first.cursor());
        SyncPulls.Page third = page(actors.staffToken(), second.cursor());

        assertThat(List.of(first.changes().size(), second.changes().size(), third.changes().size()))
                .containsExactly(PAGE_SIZE, PAGE_SIZE, 1);
        assertThat(List.of(first.hasMore(), second.hasMore(), third.hasMore())).containsExactly(true, true, false);
        List<Map<String, Object>> all = new ArrayList<>(first.changes());
        all.addAll(second.changes());
        all.addAll(third.changes());
        assertThat(keys(all)).containsExactlyElementsOf(pushed);
    }

    @Test
    void theSamePageAskedAgainIsTheSamePage() {
        String since = currentCursor(actors.staffToken());
        Instant at = now();
        List<Map<String, Object>> batch = new ArrayList<>();
        for (int i = 0; i < PAGE_SIZE + 1; i++) {
            batch.add(supplier(rows.newSupplier(), "Distribuidora " + i, at, null));
        }
        push(actors.managerToken(), batch).then().statusCode(200);

        SyncPulls.Page once = page(actors.staffToken(), since);
        SyncPulls.Page again = page(actors.staffToken(), since);

        assertThat(again.body()).isEqualTo(once.body());
    }

    @Test
    void anEmptyPageKeepsTheCursor() {
        String since = currentCursor(actors.staffToken());

        SyncPulls.Page page = page(actors.staffToken(), since);

        assertThat(page.changes()).isEmpty();
        assertThat(page.hasMore()).isFalse();
        assertThat(page.cursor()).isEqualTo(since);
    }

    @Test
    void aDeletedSupplierAndItsProductsArePulledWithTheirDeletion() {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant at = now();
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at))).then().statusCode(200);
        String since = currentCursor(actors.staffToken());
        Instant deletedAt = at.plus(Duration.ofSeconds(1));

        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", deletedAt, deletedAt)))
                .then().statusCode(200);

        List<Map<String, Object>> changes = pullAll(actors.staffToken(), since).changes();
        assertThat(keys(changes)).containsExactly("SUPPLIER:" + supplier, "PRODUCT:" + product);
        assertThat(last(changes, "SUPPLIER", supplier)).containsEntry("deletedAt", deletedAt.toString());
        assertThat(last(changes, "PRODUCT", product)).containsEntry("deletedAt", deletedAt.toString());
    }

    @Test
    void aPullFromTheStartIncludesDeletedRows() {
        UUID supplier = rows.newSupplier();
        Instant at = now();
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, at))).then().statusCode(200);

        List<Map<String, Object>> changes = pullAll(actors.staffToken(), null).changes();

        assertThat(last(changes, "SUPPLIER", supplier)).containsEntry("deletedAt", at.toString());
    }

    @Test
    void theUserDirectoryHasTheIdUsernameAndActiveOnly() throws SQLException {
        String since = currentCursor(actors.staffToken());
        String username = TestUsers.uniqueUsername("gerente-diretorio");
        String email = UUID.randomUUID() + "@beverage-inventory.test";
        UUID user = users.create(username, TestUsers.randomPassword(), "staff", true, email);
        users.deactivate(actors.otherStaff());

        SyncPulls.Page page = page(actors.staffToken(), since);

        assertThat(keys(page.changes())).containsExactly("USER:" + user, "USER:" + actors.otherStaff());
        assertThat(last(page.changes(), "USER", user)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "id", user.toString(), "username", username, "active", true));
        assertThat(last(page.changes(), "USER", actors.otherStaff())).containsEntry("active", false);
        assertThat(page.body()).doesNotContain(TestUsers.NAME).doesNotContain(email).doesNotContain("$2")
                .doesNotContain("\"name\"").doesNotContainIgnoringCase("email")
                .doesNotContainIgnoringCase("password").doesNotContainIgnoringCase("role");
    }
}
