package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Constraints of count and count_item (#44). Each test runs in a transaction that is rolled back. */
@QuarkusTest
class CountSchemaIT {

    @Inject
    DataSource dataSource;

    private SchemaRows rows;
    private UUID supplier;
    private UUID product;
    private UUID staff;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
        supplier = rows.supplier();
        product = rows.product(supplier);
        staff = rows.staff("ana");
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void acceptsACountWithAnItemOfZeroUnits() throws SQLException {
        UUID count = rows.count(supplier, staff, staff);
        rows.countItem(count, product, 0);

        assertThat(rows.longValue("SELECT count(*) FROM count_item WHERE count_id = ?", count)).isEqualTo(1);
    }

    @Test
    void rejectsACountOfAnUnknownSupplier() {
        assertRejected(FOREIGN_KEY, "count_supplier_fk", () -> rows.count(UUID.randomUUID(), staff, staff));
    }

    @Test
    void rejectsACountOfAnUnknownAuthor() {
        assertRejected(FOREIGN_KEY, "count_author_fk", () -> rows.count(supplier, UUID.randomUUID(), staff));
    }

    @Test
    void rejectsACountOfAnUnknownSender() {
        assertRejected(FOREIGN_KEY, "count_sender_fk", () -> rows.count(supplier, staff, UUID.randomUUID()));
    }

    @Test
    void rejectsAnItemOfAnUnknownCount() {
        assertRejected(FOREIGN_KEY, "count_item_count_fk", () -> rows.countItem(UUID.randomUUID(), product, 1));
    }

    @Test
    void rejectsAnItemOfAnUnknownProduct() throws SQLException {
        UUID count = rows.count(supplier, staff, staff);

        assertRejected(FOREIGN_KEY, "count_item_product_fk", () -> rows.countItem(count, UUID.randomUUID(), 1));
    }

    @Test
    void rejectsANegativeQuantity() throws SQLException {
        UUID count = rows.count(supplier, staff, staff);

        assertRejected(CHECK, "count_item_quantity_check", () -> rows.countItem(count, product, -1));
    }

    @Test
    void receivedAtDefaultsToTheServerTime() throws SQLException {
        UUID count = rows.count(supplier, staff, staff);

        assertThat(rows.longValue(
                "SELECT count(*) FROM count WHERE id = ? AND received_at = transaction_timestamp()", count))
                .isEqualTo(1);
    }
}
