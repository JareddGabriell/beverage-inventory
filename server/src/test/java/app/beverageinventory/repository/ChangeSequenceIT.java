package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Every synced table has a change sequence number from one global sequence,
 * set by the database on insert and on update (#44), and the id of the
 * transaction that wrote the row (#58). The pull orders changes by both
 * (V5, offline-sync.md).
 */
@QuarkusTest
class ChangeSequenceIT {

    /** One literal query per synced table, so no SQL is built from a table name. */
    private static final Map<String, String> CHANGE_SEQ_OF = Map.of(
            "app_user", "SELECT change_seq FROM app_user WHERE id = ?",
            "supplier", "SELECT change_seq FROM supplier WHERE id = ?",
            "product", "SELECT change_seq FROM product WHERE id = ?",
            "stock_count", "SELECT change_seq FROM stock_count WHERE id = ?",
            "stock_count_item", "SELECT change_seq FROM stock_count_item WHERE id = ?",
            "stock_count_edit", "SELECT change_seq FROM stock_count_edit WHERE id = ?",
            "supplier_order", "SELECT change_seq FROM supplier_order WHERE id = ?");

    /** Whether the row was written by the current transaction, which wrote every row of a test. */
    private static final Map<String, String> WRITTEN_BY_THIS_TRANSACTION = Map.of(
            "app_user", "SELECT count(*) FROM app_user WHERE id = ? AND change_xid = pg_current_xact_id()",
            "supplier", "SELECT count(*) FROM supplier WHERE id = ? AND change_xid = pg_current_xact_id()",
            "product", "SELECT count(*) FROM product WHERE id = ? AND change_xid = pg_current_xact_id()",
            "stock_count", "SELECT count(*) FROM stock_count WHERE id = ? AND change_xid = pg_current_xact_id()",
            "stock_count_item",
            "SELECT count(*) FROM stock_count_item WHERE id = ? AND change_xid = pg_current_xact_id()",
            "stock_count_edit",
            "SELECT count(*) FROM stock_count_edit WHERE id = ? AND change_xid = pg_current_xact_id()",
            "supplier_order",
            "SELECT count(*) FROM supplier_order WHERE id = ? AND change_xid = pg_current_xact_id()");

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
    void everySyncedTableTakesItsNumberFromOneSequenceOnInsert() throws SQLException {
        UUID user = rows.staff("ana");
        UUID supplier = rows.supplier();
        UUID product = rows.product(supplier);
        UUID count = rows.stockCount(supplier, user, user);
        UUID item = rows.stockCountItem(count, product, 3);
        UUID edit = rows.countEdit(count, product, user, 3, 4);
        UUID order = rows.supplierOrder(count, supplier, user);

        List<Long> inInsertOrder = List.of(
                changeSeq("app_user", user),
                changeSeq("supplier", supplier),
                changeSeq("product", product),
                changeSeq("stock_count", count),
                changeSeq("stock_count_item", item),
                changeSeq("stock_count_edit", edit),
                changeSeq("supplier_order", order));

        assertThat(inInsertOrder).allSatisfy(value -> assertThat(value).isPositive());
        assertThat(inInsertOrder).as("one sequence across the tables, in write order").isSorted().doesNotHaveDuplicates();
    }

    @Test
    void anUpdateTakesANewNumber() throws SQLException {
        UUID supplier = rows.supplier();
        long inserted = changeSeq("supplier", supplier);
        UUID other = rows.supplier();
        long otherInserted = changeSeq("supplier", other);

        rows.update("UPDATE supplier SET name = 'Distribuidora Renomeada' WHERE id = ?", supplier);

        assertThat(inserted).isPositive();
        assertThat(changeSeq("supplier", supplier))
                .as("an updated row moves after every row written before the update")
                .isGreaterThan(otherInserted);
    }

    @Test
    void theClientCannotChooseTheNumber() throws SQLException {
        UUID supplier = UUID.randomUUID();
        rows.update("INSERT INTO supplier (id, name, updated_at, change_seq) VALUES (?, 'Distribuidora Teste', now(), ?)",
                supplier, -1L);

        assertThat(changeSeq("supplier", supplier)).isPositive();
    }

    @Test
    void theNumberIsNeverNull() throws SQLException {
        UUID supplier = rows.supplier();

        assertThat(rows.longValue("SELECT count(*) FROM supplier WHERE id = ? AND change_seq IS NOT NULL", supplier))
                .isEqualTo(1);
    }

    @Test
    void everySyncedTableRecordsTheTransactionThatWroteTheRow() throws SQLException {
        UUID user = rows.staff("ana");
        UUID supplier = rows.supplier();
        UUID product = rows.product(supplier);
        UUID count = rows.stockCount(supplier, user, user);
        UUID item = rows.stockCountItem(count, product, 3);
        UUID edit = rows.countEdit(count, product, user, 3, 4);
        UUID order = rows.supplierOrder(count, supplier, user);

        Map<String, UUID> written = Map.of("app_user", user, "supplier", supplier, "product", product,
                "stock_count", count, "stock_count_item", item, "stock_count_edit", edit, "supplier_order", order);
        for (Map.Entry<String, UUID> row : written.entrySet()) {
            assertThat(rows.longValue(WRITTEN_BY_THIS_TRANSACTION.get(row.getKey()), row.getValue()))
                    .as(row.getKey()).isOne();
        }
    }

    @Test
    void theClientCannotChooseTheTransaction() throws SQLException {
        UUID supplier = UUID.randomUUID();
        rows.update("INSERT INTO supplier (id, name, updated_at, change_xid) VALUES (?, 'Distribuidora Teste', now(),"
                + " '3'::xid8)", supplier);

        assertThat(rows.longValue(WRITTEN_BY_THIS_TRANSACTION.get("supplier"), supplier)).isOne();
    }

    private long changeSeq(String table, UUID id) throws SQLException {
        return rows.longValue(CHANGE_SEQ_OF.get(table), id);
    }
}
