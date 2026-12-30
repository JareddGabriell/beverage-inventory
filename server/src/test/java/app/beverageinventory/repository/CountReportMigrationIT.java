package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * V8 on a database that already has data (#133): a schema of its own goes to
 * V7, gets a count, and is then migrated. Values are invented.
 */
@QuarkusTest
class CountReportMigrationIT {

    private static final List<String> ROWS = List.of(
            "INSERT INTO app_user (id, username, role, active, password_hash, created_at, updated_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000b1', 'ana', 'staff', true, 'x', now(), now())",
            "INSERT INTO supplier (id, name, updated_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000c1', 'Distribuidora Teste', now())",
            "INSERT INTO product (id, supplier_id, name, package_type, units_per_package, updated_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000a1', '00000000-0000-4000-8000-0000000000c1',"
                    + " 'Refrigerante', 'BOX', 12, now())",
            "INSERT INTO stock_count (id, author_id, sender_id, counted_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000d1', '00000000-0000-4000-8000-0000000000b1',"
                    + " '00000000-0000-4000-8000-0000000000b1', now())",
            "INSERT INTO stock_count_item (id, stock_count_id, product_id, quantity)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000e1', '00000000-0000-4000-8000-0000000000d1',"
                    + " '00000000-0000-4000-8000-0000000000a1', 7)");

    /** Each trigger of the schema, as its table and its name. */
    private static final String TRIGGERS = "SELECT c.relname, t.tgname FROM pg_trigger t JOIN pg_class c ON c.oid ="
            + " t.tgrelid WHERE NOT t.tgisinternal AND c.relnamespace = current_schema()::regnamespace";

    @Inject
    Flyway flyway;

    @Inject
    DataSource dataSource;

    private MigratedSchema schema;

    @BeforeEach
    void open() throws SQLException {
        schema = MigratedSchema.at("7", "count_report_migration_it", flyway, dataSource);
        for (String row : ROWS) {
            schema.execute(row);
        }
    }

    @AfterEach
    void close() throws SQLException {
        schema.close();
    }

    /** change_seq is part of the rows: a count that moved would be pulled again by every phone. */
    @Test
    void theCountsAndTheirItemsStayAsTheyWereWithoutAStart() throws SQLException {
        String count = "SELECT id, author_id, sender_id, counted_at, received_at, change_seq, change_xid FROM stock_count";
        List<String> counts = schema.rows(count);
        List<String> items = schema.rows("SELECT * FROM stock_count_item");

        schema.migrateTo("8");

        assertThat(schema.rows(count)).isEqualTo(counts).hasSize(1);
        assertThat(schema.rows("SELECT * FROM stock_count_item")).isEqualTo(items).hasSize(1);
        assertThat(columns("stock_count")).contains("started_at|YES");
        assertThat(schema.rows("SELECT started_at FROM stock_count")).containsExactly("null");
    }

    /** Without both columns the rows of a new table never reach the pull (server-architecture.md). */
    @Test
    void theNewSyncedTablesHaveTheirPlaceInTheChangeOrder() throws SQLException {
        schema.migrateTo("8");

        for (String table : List.of("stock_count_edit", "supplier_order", "restaurant_settings")) {
            assertThat(columns(table)).as(table).contains("change_seq|NO", "change_xid|NO");
            assertThat(schema.rows(TRIGGERS)).as(table).contains(table + "|" + table + "_change_seq");
        }
    }

    /** Each column of a table with whether it accepts null. */
    private List<String> columns(String table) throws SQLException {
        return schema.rows("SELECT table_name, column_name, is_nullable FROM information_schema.columns"
                + " WHERE table_schema = current_schema()").stream()
                .filter(column -> column.startsWith(table + "|"))
                .map(column -> column.substring(table.length() + 1)).toList();
    }
}
