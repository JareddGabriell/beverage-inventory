package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncRequests.item;
import static app.beverageinventory.api.sync.SyncRequests.now;
import static app.beverageinventory.api.sync.SyncRequests.product;
import static app.beverageinventory.api.sync.SyncRequests.push;
import static app.beverageinventory.api.sync.SyncRequests.supplier;
import static app.beverageinventory.api.sync.SyncRequests.with;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Catalog edits through POST /sync/push (#57): last-write-wins on the
 * device's updated_at, the 5-minute rule, edits by the manager only, and the
 * soft delete of a supplier's products. Every item gets its own result, and
 * a refused item never stops the rest of the batch.
 */
@QuarkusTest
class SyncPushCatalogIT {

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
    void theManagerCreatesASupplierAndItsProduct() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant at = now();

        Response response = push(actors.managerToken(), List.of(
                supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at)));

        response.then().statusCode(200);
        JsonPath body = response.jsonPath();
        assertThat(body.getString("version")).isEqualTo("v2");
        assertThat(body.getList("results.type")).containsExactly("SUPPLIER", "PRODUCT");
        assertThat(body.getList("results.id")).containsExactly(supplier.toString(), product.toString());
        assertThat(body.getList("results.result")).containsExactly("applied", "applied");
        assertThat(body.getList("results.reason")).containsExactly(null, null);
        Map<String, Object> stored = rows.row("product", product);
        assertThat(stored).containsEntry("supplier_id", supplier).containsEntry("name", "Refrigerante Teste")
                .containsEntry("description", "Lata 350 ml").containsEntry("units_per_package", 12)
                .containsEntry("package_type", "BUNDLE").containsEntry("updated_at", at);
        assertThat(rows.row("supplier", supplier)).containsEntry("name", "Distribuidora Teste")
                .containsEntry("whatsapp", "+55 67 99999-0000").containsEntry("notes", "Entrega às terças");
    }

    @Test
    void aNewerVersionReplacesTheStoredOne() throws SQLException {
        UUID supplier = rows.newSupplier();
        Instant first = now().minus(Duration.ofMinutes(10));
        push(actors.managerToken(), List.of(supplier(supplier, "Nome Antigo", first, null))).then().statusCode(200);

        Response response = push(actors.managerToken(),
                List.of(supplier(supplier, "Nome Novo", first.plusMillis(1), null)));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("supplier", supplier)).containsEntry("name", "Nome Novo");
    }

    @Test
    void anOlderVersionArrivingAfterANewerOneIsStale() throws SQLException {
        UUID supplier = rows.newSupplier();
        Instant newer = now();
        push(actors.managerToken(), List.of(supplier(supplier, "Nome Novo", newer, null))).then().statusCode(200);

        Response response = push(actors.managerToken(),
                List.of(supplier(supplier, "Nome Antigo", newer.minusSeconds(60), null)));

        assertThat(results(response)).containsExactly("stale");
        assertThat(reasons(response)).containsExactly("OLDER_THAN_STORED");
        assertThat(rows.row("supplier", supplier)).containsEntry("name", "Nome Novo").containsEntry("updated_at", newer);
    }

    @Test
    void aStaffMembersCatalogEditIsForbiddenAndTheCountInTheSameBatchApplies() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant at = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", at, null),
                product(product, supplier, "Refrigerante Teste", at))).then().statusCode(200);
        UUID count = rows.newCount();

        Response response = push(actors.staffToken(), List.of(
                supplier(supplier, "Editado pela equipe", now(), null),
                SyncRequests.count(count, actors.staff(), now(),
                        List.of(SyncRequests.line(UUID.randomUUID(), product, 7)))));

        assertThat(results(response)).containsExactly("forbidden", "applied");
        assertThat(reasons(response)).containsExactly("STAFF_CANNOT_EDIT_CATALOG", null);
        assertThat(rows.row("supplier", supplier)).containsEntry("name", "Distribuidora Teste");
        assertThat(rows.lines(count)).containsEntry(product, 7);
    }

    @Test
    void anUpdatedAtMoreThanFiveMinutesAheadIsInvalid() throws SQLException {
        UUID ahead = rows.newSupplier();
        UUID withinFiveMinutes = rows.newSupplier();

        Response response = push(actors.managerToken(), List.of(
                supplier(ahead, "Relógio Adiantado", now().plus(Duration.ofMinutes(6)), null),
                supplier(withinFiveMinutes, "Relógio Quase Certo", now().plus(Duration.ofMinutes(4)), null)));

        assertThat(results(response)).containsExactly("invalid", "applied");
        assertThat(reasons(response)).containsExactly("UPDATED_AT_IN_FUTURE", null);
        assertThat(rows.rowsWithId("supplier", ahead)).isZero();
    }

    @Test
    void deletingASupplierSoftDeletesItsProducts() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID first = rows.newProduct();
        UUID second = rows.newProduct();
        Instant created = now().minusSeconds(120);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", created, null),
                product(first, supplier, "Refrigerante Teste", created),
                product(second, supplier, "Suco Teste", created))).then().statusCode(200);
        Instant deleted = now().minusSeconds(60);

        Response response = push(actors.managerToken(),
                List.of(supplier(supplier, "Distribuidora Teste", deleted, deleted)));

        assertThat(results(response)).containsExactly("applied");
        assertThat(rows.row("supplier", supplier)).containsEntry("deleted_at", deleted);
        for (UUID product : List.of(first, second)) {
            assertThat(rows.row("product", product)).containsEntry("deleted_at", deleted)
                    .containsEntry("updated_at", deleted);
        }
    }

    @Test
    void aProductEditArrivingAfterItsSupplierWasDeleted() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant created = now().minusSeconds(180);
        Instant deleted = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", created, null),
                product(product, supplier, "Refrigerante Teste", created))).then().statusCode(200);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", deleted, deleted)))
                .then().statusCode(200);

        Response response = push(actors.managerToken(), List.of(
                product(product, supplier, "Editado antes da exclusão", created.plusSeconds(60)),
                product(product, supplier, "Editado depois da exclusão", now())));

        assertThat(results(response)).containsExactly("stale", "invalid");
        assertThat(reasons(response)).containsExactly("OLDER_THAN_STORED", "SUPPLIER_DELETED");
        assertThat(rows.row("product", product)).containsEntry("name", "Refrigerante Teste")
                .containsEntry("deleted_at", deleted);
    }

    @Test
    void aProductOfAnUnknownSupplierIsInvalid() throws SQLException {
        UUID product = rows.newProduct();

        Response response = push(actors.managerToken(),
                List.of(product(product, UUID.randomUUID(), "Refrigerante Teste", now())));

        assertThat(results(response)).containsExactly("invalid");
        assertThat(reasons(response)).containsExactly("UNKNOWN_SUPPLIER");
        assertThat(rows.rowsWithId("product", product)).isZero();
    }

    @Test
    void aBrokenFieldRuleRefusesOnlyItsItem() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID broken = rows.newProduct();
        UUID fine = rows.newProduct();
        Instant at = now();

        Response response = push(actors.managerToken(), List.of(
                supplier(supplier, "Distribuidora Teste", at, null),
                with(product(broken, supplier, "Pacote Vazio", at), "unitsPerPackage", 0),
                product(fine, supplier, "Refrigerante Teste", at)));

        assertThat(results(response)).containsExactly("applied", "invalid", "applied");
        assertThat(reasons(response)).containsExactly(null, "UNITS_PER_PACKAGE_BELOW_ONE", null);
        assertThat(rows.rowsWithId("product", broken)).isZero();
    }

    @Test
    void aSingleUnitIsAPackageOfOneAndAnUnknownPackageTypeIsMalformed() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID single = rows.newProduct();
        UUID singleOfTwelve = rows.newProduct();
        UUID unknown = rows.newProduct();
        Instant at = now();

        Response response = push(actors.managerToken(), List.of(
                supplier(supplier, "Distribuidora Teste", at, null),
                with(with(product(single, supplier, "Vinho Teste", at), "packageType", "UNIT"), "unitsPerPackage", 1),
                with(product(singleOfTwelve, supplier, "Suco Teste", at), "packageType", "UNIT"),
                with(product(unknown, supplier, "Refrigerante Teste", at), "packageType", "PALLET")));

        assertThat(results(response)).containsExactly("applied", "applied", "invalid", "invalid");
        assertThat(reasons(response)).containsExactly(null, null, "UNIT_HOLDS_ONE", "MALFORMED_ITEM");
        assertThat(rows.row("product", single)).containsEntry("package_type", "UNIT")
                .containsEntry("units_per_package", 1);
        assertThat(rows.rowsWithId("product", singleOfTwelve)).isZero();
        assertThat(rows.rowsWithId("product", unknown)).isZero();
    }

    /** A queue filled by a build from before the package types (#118): the same default as V7. */
    @Test
    void aProductQueuedWithoutAPackageTypeGetsTheDefaultOfItsUnits() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID twelve = rows.newProduct();
        UUID one = rows.newProduct();
        Instant at = now();

        Response response = push(actors.managerToken(), List.of(
                supplier(supplier, "Distribuidora Teste", at, null),
                with(product(twelve, supplier, "Refrigerante Teste", at), "packageType", null),
                with(with(product(one, supplier, "Vinho Teste", at), "packageType", null), "unitsPerPackage", 1)));

        assertThat(results(response)).containsExactly("applied", "applied", "applied");
        assertThat(rows.row("product", twelve)).containsEntry("package_type", "BOX");
        assertThat(rows.row("product", one)).containsEntry("package_type", "UNIT");
    }

    /**
     * A queue filled by a build from before #123 still has the minimum and
     * the target stock. Nothing reads them: not even a pair that was once
     * refused stops the edit, and the stored columns stay as they were.
     */
    @Test
    void theStockLevelsOfAnOlderBuildAreIgnoredAndTheStoredOnesStay() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant created = now().minusSeconds(60);
        push(actors.managerToken(), List.of(supplier(supplier, "Distribuidora Teste", created, null),
                product(product, supplier, "Refrigerante Teste", created))).then().statusCode(200);
        rows.storeStockLevels(product, 10, 24);
        Map<String, Object> edit = with(with(product(product, supplier, "Refrigerante Editado", created.plusSeconds(30)),
                "minStock", 30), "targetStock", 12);

        Response first = push(actors.managerToken(), List.of(edit));
        Response resent = push(actors.managerToken(), List.of(edit));

        assertThat(reasons(first)).containsExactly((String) null);
        assertThat(results(first)).containsExactly("applied");
        assertThat(results(resent)).containsExactly("duplicate");
        assertThat(rows.row("product", product)).containsEntry("name", "Refrigerante Editado")
                .containsEntry("min_stock", 10).containsEntry("target_stock", 24);
    }

    @Test
    void aNewProductOfAnOlderBuildIsStoredWithoutItsStockLevels() throws SQLException {
        UUID supplier = rows.newSupplier();
        UUID product = rows.newProduct();
        Instant at = now();

        Response response = push(actors.managerToken(), List.of(
                supplier(supplier, "Distribuidora Teste", at, null),
                with(with(product(product, supplier, "Refrigerante Teste", at), "minStock", 10), "targetStock", 24)));

        assertThat(results(response)).containsExactly("applied", "applied");
        assertThat(rows.row("product", product)).containsEntry("min_stock", null).containsEntry("target_stock", null);
    }

    @Test
    void aMalformedItemIsInvalidAndTheRestApplies() throws SQLException {
        UUID supplier = rows.newSupplier();
        Map<String, Object> noUpdatedAt = new LinkedHashMap<>();
        noUpdatedAt.put("id", UUID.randomUUID().toString());
        noUpdatedAt.put("name", "Sem Data");
        Map<String, Object> badId = new LinkedHashMap<>();
        badId.put("id", "not-a-uuid");
        badId.put("name", "Id Ruim");
        badId.put("updatedAt", now().toString());

        Response response = push(actors.managerToken(), List.of(
                item("WAREHOUSE", Map.of("id", UUID.randomUUID().toString())),
                item("SUPPLIER", noUpdatedAt),
                item("SUPPLIER", badId),
                supplier(supplier, "Distribuidora Teste", now(), null)));

        assertThat(results(response)).containsExactly("invalid", "invalid", "invalid", "applied");
        assertThat(reasons(response)).containsExactly("MALFORMED_ITEM", "MALFORMED_ITEM", "MALFORMED_ITEM", null);
        assertThat(response.jsonPath().getList("results.type")).containsExactly("WAREHOUSE", "SUPPLIER", "SUPPLIER",
                "SUPPLIER");
    }

    private static List<String> results(Response response) {
        response.then().statusCode(200);
        return response.jsonPath().getList("results.result", String.class);
    }

    private static List<String> reasons(Response response) {
        return response.jsonPath().getList("results.reason", String.class);
    }
}
