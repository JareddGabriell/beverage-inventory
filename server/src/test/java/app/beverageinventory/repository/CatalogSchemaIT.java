package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.NOT_NULL;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Constraints of supplier and product (#44). Each test runs in a transaction that is rolled back. */
@QuarkusTest
class CatalogSchemaIT {

    @Inject
    DataSource dataSource;

    private SchemaRows rows;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void acceptsProductsAtTheBoundaries() throws SQLException {
        UUID supplier = rows.supplier();

        assertThatCode(() -> {
            rows.product(supplier, 1, null, null);
            rows.product(supplier, 1, 0, 0);
            rows.product(supplier, 12, 10, 10);
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsASupplierWithoutAnId() {
        assertRejected(NOT_NULL, "column \"id\"", () -> rows.update(
                "INSERT INTO supplier (name, updated_at) VALUES ('Distribuidora Teste', now())"));
    }

    @Test
    void rejectsAProductOfAnUnknownSupplier() {
        assertRejected(FOREIGN_KEY, "product_supplier_fk", () -> rows.product(UUID.randomUUID()));
    }

    @Test
    void rejectsZeroUnitsPerPackage() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_units_per_package_check", () -> rows.product(supplier, 0, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"BOX", "BUNDLE", "CRATE", "UNIT"})
    void acceptsEveryPackageTypeWithOneUnit(String packageType) throws SQLException {
        UUID supplier = rows.supplier();

        assertThatCode(() -> rows.product(supplier, packageType, 1, null, null)).doesNotThrowAnyException();
    }

    @Test
    void rejectsAnUnknownPackageType() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_package_type_check", () -> rows.product(supplier, "PALLET", 6, null, null));
    }

    @Test
    void rejectsAProductWithoutAPackageType() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(NOT_NULL, "package_type", () -> rows.product(supplier, null, 6, null, null));
    }

    @Test
    void rejectsASingleUnitThatHoldsMoreThanOne() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_unit_holds_one_check", () -> rows.product(supplier, "UNIT", 6, null, null));
    }

    @Test
    void rejectsAMinimumWithoutATarget() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_stock_pair_check", () -> rows.product(supplier, 6, 10, null));
    }

    @Test
    void rejectsATargetWithoutAMinimum() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_stock_pair_check", () -> rows.product(supplier, 6, null, 24));
    }

    @Test
    void rejectsAMinimumAboveTheTarget() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_min_le_target_check", () -> rows.product(supplier, 6, 25, 24));
    }

    @Test
    void rejectsANegativeMinimum() throws SQLException {
        UUID supplier = rows.supplier();

        assertRejected(CHECK, "product_min_stock_check", () -> rows.product(supplier, 6, -1, 24));
    }
}
