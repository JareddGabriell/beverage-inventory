package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Constraints of stock_count and stock_count_item (#44). Each test runs in a transaction that is rolled back. */
@QuarkusTest
class StockCountSchemaIT {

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
        UUID count = rows.stockCount(supplier, staff, staff);
        rows.stockCountItem(count, product, 0);

        assertThat(rows.longValue("SELECT count(*) FROM stock_count_item WHERE stock_count_id = ?", count)).isEqualTo(1);
    }

    /** A count is of the whole stock since V7. The counts made before it keep their supplier. */
    @Test
    void acceptsACountWithoutASupplier() {
        assertThatCode(() -> rows.stockCount(null, staff, staff)).doesNotThrowAnyException();
    }

    @Test
    void rejectsACountOfAnUnknownSupplier() {
        assertRejected(FOREIGN_KEY, "stock_count_supplier_fk", () -> rows.stockCount(UUID.randomUUID(), staff, staff));
    }

    @Test
    void rejectsACountOfAnUnknownAuthor() {
        assertRejected(FOREIGN_KEY, "stock_count_author_fk", () -> rows.stockCount(supplier, UUID.randomUUID(), staff));
    }

    @Test
    void rejectsACountOfAnUnknownSender() {
        assertRejected(FOREIGN_KEY, "stock_count_sender_fk", () -> rows.stockCount(supplier, staff, UUID.randomUUID()));
    }

    @Test
    void rejectsAnItemOfAnUnknownCount() {
        assertRejected(FOREIGN_KEY, "stock_count_item_count_fk", () -> rows.stockCountItem(UUID.randomUUID(), product, 1));
    }

    @Test
    void rejectsAnItemOfAnUnknownProduct() throws SQLException {
        UUID count = rows.stockCount(supplier, staff, staff);

        assertRejected(FOREIGN_KEY, "stock_count_item_product_fk", () -> rows.stockCountItem(count, UUID.randomUUID(), 1));
    }

    @Test
    void rejectsANegativeQuantity() throws SQLException {
        UUID count = rows.stockCount(supplier, staff, staff);

        assertRejected(CHECK, "stock_count_item_quantity_check", () -> rows.stockCountItem(count, product, -1));
    }

    @Test
    void rejectsTheSameProductTwiceInACount() throws SQLException {
        UUID count = rows.stockCount(supplier, staff, staff);
        rows.stockCountItem(count, product, 3);

        assertRejected(UNIQUE, "stock_count_item_count_product_key", () -> rows.stockCountItem(count, product, 5));
    }

    @Test
    void acceptsTheSameProductInTwoCounts() throws SQLException {
        UUID first = rows.stockCount(supplier, staff, staff);
        UUID second = rows.stockCount(supplier, staff, staff);
        rows.stockCountItem(first, product, 3);
        rows.stockCountItem(second, product, 5);

        assertThat(rows.longValue("SELECT count(*) FROM stock_count_item WHERE product_id = ?", product)).isEqualTo(2);
    }

    @Test
    void receivedAtDefaultsToTheServerTime() throws SQLException {
        UUID count = rows.stockCount(supplier, staff, staff);

        assertThat(rows.longValue(
                "SELECT count(*) FROM stock_count WHERE id = ? AND received_at = transaction_timestamp()", count))
                .isEqualTo(1);
    }
}
