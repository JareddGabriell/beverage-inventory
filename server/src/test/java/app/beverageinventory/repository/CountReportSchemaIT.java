package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.AT;
import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import app.beverageinventory.domain.RestaurantSettings;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Constraints of the tables of V8 (#133): the edits of a count, the orders
 * and the settings. Each test runs in a transaction that is rolled back.
 */
@QuarkusTest
class CountReportSchemaIT {

    @Inject
    DataSource dataSource;

    private SchemaRows rows;
    private UUID supplier;
    private UUID product;
    private UUID staff;
    private UUID count;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
        supplier = rows.supplier();
        product = rows.product(supplier);
        staff = rows.staff("ana");
        count = rows.stockCount(null, staff, staff);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void aCountMayStartWhenItEndsButNotLater() throws SQLException {
        rows.update("UPDATE stock_count SET started_at = counted_at WHERE id = ?", count);

        assertRejected(CHECK, "stock_count_start_check", () -> rows.update(
                "UPDATE stock_count SET started_at = counted_at + interval '1 millisecond' WHERE id = ?", count));
    }

    @Test
    void anEditMayAddAProductAndSetZeroUnits() {
        assertThatCode(() -> rows.countEdit(count, product, staff, null, 0)).doesNotThrowAnyException();
        assertThatCode(() -> rows.countEdit(count, product, staff, 0, 3)).doesNotThrowAnyException();
    }

    @Test
    void anEditHasNoNegativeUnits() throws SQLException {
        rows.countEdit(count, product, staff, 0, 0);

        assertRejected(CHECK, "stock_count_edit_new_quantity_check", () -> rows.countEdit(count, product, staff, 0, -1));
    }

    @Test
    void theOldUnitsOfAnEditAreNotNegative() {
        assertRejected(CHECK, "stock_count_edit_old_quantity_check", () -> rows.countEdit(count, product, staff, -1, 0));
    }

    @Test
    void anEditNeedsItsCount() {
        assertRejected(FOREIGN_KEY, "stock_count_edit_count_fk",
                () -> rows.countEdit(UUID.randomUUID(), product, staff, 1, 2));
    }

    @Test
    void anEditNeedsItsProduct() {
        assertRejected(FOREIGN_KEY, "stock_count_edit_product_fk",
                () -> rows.countEdit(count, UUID.randomUUID(), staff, 1, 2));
    }

    @Test
    void anEditNeedsItsAuthor() {
        assertRejected(FOREIGN_KEY, "stock_count_edit_author_fk",
                () -> rows.countEdit(count, product, UUID.randomUUID(), 1, 2));
    }

    @Test
    void oneCountHasSeveralOrdersOfOneSupplier() throws SQLException {
        rows.supplierOrder(count, supplier, staff);
        rows.supplierOrder(count, supplier, staff);

        assertThat(rows.longValue("SELECT count(*) FROM supplier_order WHERE stock_count_id = ?", count)).isEqualTo(2);
    }

    @Test
    void anOrderNeedsItsCount() {
        assertRejected(FOREIGN_KEY, "supplier_order_count_fk",
                () -> rows.supplierOrder(UUID.randomUUID(), supplier, staff));
    }

    @Test
    void anOrderNeedsItsSupplier() {
        assertRejected(FOREIGN_KEY, "supplier_order_supplier_fk",
                () -> rows.supplierOrder(count, UUID.randomUUID(), staff));
    }

    @Test
    void anOrderHasOneLinePerProduct() throws SQLException {
        UUID order = rows.supplierOrder(count, supplier, staff);
        rows.supplierOrderItem(order, product, 1, "BOX", 1);

        assertRejected(UNIQUE, "supplier_order_item_pkey", () -> rows.supplierOrderItem(order, product, 2, "BOX", 12));
    }

    @Test
    void aLineOfAnOrderHasAtLeastOnePackage() throws SQLException {
        UUID order = rows.supplierOrder(count, supplier, staff);

        assertRejected(CHECK, "supplier_order_item_packages_check",
                () -> rows.supplierOrderItem(order, product, 0, "BOX", 12));
    }

    @Test
    void aLineOfAnOrderHasAtLeastOneUnitPerPackage() throws SQLException {
        UUID order = rows.supplierOrder(count, supplier, staff);

        assertRejected(CHECK, "supplier_order_item_units_per_package_check",
                () -> rows.supplierOrderItem(order, product, 1, "BOX", 0));
    }

    @Test
    void aLineSoldByTheUnitHoldsOne() throws SQLException {
        UUID order = rows.supplierOrder(count, supplier, staff);

        assertRejected(CHECK, "supplier_order_item_unit_holds_one_check",
                () -> rows.supplierOrderItem(order, product, 1, "UNIT", 2));
    }

    @Test
    void aLineOfAnOrderHasAKnownPackageType() throws SQLException {
        UUID order = rows.supplierOrder(count, supplier, staff);

        assertRejected(CHECK, "supplier_order_item_package_type_check",
                () -> rows.supplierOrderItem(order, product, 1, "PALLET", 2));
    }

    /** Two phones that each made an id would leave two settings (#133). */
    @Test
    void theSettingsAreOneRecordWithAFixedId() throws SQLException {
        String insert = "INSERT INTO restaurant_settings (id, order_header, updated_at) VALUES (?, 'Pedido', ?)";
        rows.update("DELETE FROM restaurant_settings");
        assertThat(rows.update(insert, RestaurantSettings.ID, AT)).isOne();

        assertRejected(CHECK, "restaurant_settings_single_check", () -> rows.update(insert, UUID.randomUUID(), AT));
    }
}
