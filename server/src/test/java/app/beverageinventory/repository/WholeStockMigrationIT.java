package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * V7 on a database that already has data (#118): a schema of its own goes to
 * V6, gets a product of each kind and a count, and is then migrated. Values
 * are invented.
 */
@QuarkusTest
class WholeStockMigrationIT {

    private static final String SCHEMA = "whole_stock_migration_it";

    private static final String BOX_OF_TWELVE = "00000000-0000-4000-8000-0000000000a1";
    private static final String SINGLE = "00000000-0000-4000-8000-0000000000a2";

    private static final List<String> ROWS = List.of(
            "INSERT INTO app_user (id, username, name, role, active, password_hash, created_at, updated_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000b1', 'ana', 'Ana Teste', 'staff', true, 'x',"
                    + " now(), now())",
            "INSERT INTO supplier (id, name, updated_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000c1', 'Distribuidora Teste', now())",
            "INSERT INTO product (id, supplier_id, name, units_per_package, min_stock, target_stock, updated_at)"
                    + " VALUES ('" + BOX_OF_TWELVE + "', '00000000-0000-4000-8000-0000000000c1', 'Refrigerante', 12,"
                    + " 10, 24, '2026-12-01T10:00:00Z'),"
                    + " ('" + SINGLE + "', '00000000-0000-4000-8000-0000000000c1', 'Vinho', 1, NULL, NULL,"
                    + " '2026-12-01T10:00:00Z')",
            "INSERT INTO stock_count (id, supplier_id, author_id, sender_id, counted_at)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000d1', '00000000-0000-4000-8000-0000000000c1',"
                    + " '00000000-0000-4000-8000-0000000000b1', '00000000-0000-4000-8000-0000000000b1', now())",
            "INSERT INTO stock_count_item (id, stock_count_id, product_id, quantity)"
                    + " VALUES ('00000000-0000-4000-8000-0000000000e1', '00000000-0000-4000-8000-0000000000d1', '"
                    + BOX_OF_TWELVE + "', 7)");

    @Inject
    Flyway flyway;

    @Inject
    DataSource dataSource;

    private Connection connection;

    @BeforeEach
    void open() throws SQLException {
        connection = dataSource.getConnection();
        execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        migrateTo("6");
        execute("SET search_path TO " + SCHEMA);
        for (String row : ROWS) {
            execute(row);
        }
    }

    @AfterEach
    void close() throws SQLException {
        try {
            execute("SET search_path TO DEFAULT");
            execute("DROP SCHEMA IF EXISTS " + SCHEMA + " CASCADE");
        } finally {
            connection.close();
        }
    }

    @Test
    void theProductsGetATypeFromTheirUnitsAndKeepTheRest() throws SQLException {
        migrateTo("7");

        assertThat(rows("SELECT package_type, units_per_package, min_stock, target_stock,"
                + " updated_at = '2026-12-01T10:00:00Z' FROM product ORDER BY id"))
                .containsExactly("BOX|12|10|24|t", "UNIT|1|null|null|t");
    }

    /** The pull hands out rows by their change position, so a device learns the type only if it moved. */
    @Test
    void theProductsMoveInTheChangeOrder() throws SQLException {
        String before = rows("SELECT max(change_seq) FROM product").getFirst();

        migrateTo("7");

        assertThat(rows("SELECT count(*) FROM product WHERE change_seq > " + before)).containsExactly("2");
    }

    @Test
    void theCountsStayWithTheirSupplierAndTheirItems() throws SQLException {
        List<String> before = rows("SELECT * FROM stock_count");

        migrateTo("7");

        assertThat(rows("SELECT * FROM stock_count")).isEqualTo(before).hasSize(1);
        assertThat(rows("SELECT product_id, quantity FROM stock_count_item")).containsExactly(BOX_OF_TWELVE + "|7");
    }

    /** The next build stops asking for a name. The names already stored stay. */
    @Test
    void theNameOfAUserIsNoLongerRequired() throws SQLException {
        migrateTo("7");

        assertThat(rows("SELECT name FROM app_user")).containsExactly("Ana Teste");
        assertThat(rows("SELECT table_name FROM information_schema.columns WHERE table_schema = '" + SCHEMA
                + "' AND column_name = 'name' AND is_nullable = 'YES' ORDER BY table_name"))
                .containsExactly("app_user", "manager_sign_up");
    }

    private void migrateTo(String version) {
        Flyway.configure().configuration(flyway.getConfiguration()).schemas(SCHEMA).defaultSchema(SCHEMA)
                .target(version).load().migrate();
    }

    private void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** Each row as its values joined by a bar. */
    private List<String> rows(String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            List<String> rows = new ArrayList<>();
            while (result.next()) {
                List<String> values = new ArrayList<>();
                for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
                    values.add(String.valueOf(result.getString(i)));
                }
                rows.add(String.join("|", values));
            }
            return rows;
        }
    }
}
