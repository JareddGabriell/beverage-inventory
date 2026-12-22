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
 * set by the database on insert and on update (#44). The pull cursor is built
 * on it (offline-sync.md: pull pages ordered by the server's change sequence).
 */
@QuarkusTest
class ChangeSequenceIT {

    /** One literal query per synced table, so no SQL is built from a table name. */
    private static final Map<String, String> CHANGE_SEQ_OF = Map.of(
            "app_user", "SELECT change_seq FROM app_user WHERE id = ?",
            "supplier", "SELECT change_seq FROM supplier WHERE id = ?",
            "product", "SELECT change_seq FROM product WHERE id = ?",
            "stock_count", "SELECT change_seq FROM stock_count WHERE id = ?",
            "stock_count_item", "SELECT change_seq FROM stock_count_item WHERE id = ?");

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

        List<Long> inInsertOrder = List.of(
                changeSeq("app_user", user),
                changeSeq("supplier", supplier),
                changeSeq("product", product),
                changeSeq("stock_count", count),
                changeSeq("stock_count_item", item));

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

    private long changeSeq(String table, UUID id) throws SQLException {
        return rows.longValue(CHANGE_SEQ_OF.get(table), id);
    }
}
