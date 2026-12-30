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

    private MigratedSchema schema;

    @BeforeEach
    void open() throws SQLException {
        schema = MigratedSchema.at("6", SCHEMA, flyway, dataSource);
        for (String row : ROWS) {
            schema.execute(row);
        }
    }

    @AfterEach
    void close() throws SQLException {
        schema.close();
    }

    @Test
    void theProductsGetATypeFromTheirUnitsAndKeepTheRest() throws SQLException {
        schema.migrateTo("7");

        assertThat(schema.rows("SELECT package_type, units_per_package, min_stock, target_stock,"
                + " updated_at = '2026-12-01T10:00:00Z' FROM product ORDER BY id"))
                .containsExactly("BOX|12|10|24|t", "UNIT|1|null|null|t");
    }

    /** The pull hands out rows by their change position, so a device learns the type only if it moved. */
    @Test
    void theProductsMoveInTheChangeOrder() throws SQLException {
        String before = schema.rows("SELECT max(change_seq) FROM product").getFirst();

        schema.migrateTo("7");

        assertThat(schema.rows("SELECT count(*) FROM product WHERE change_seq > " + before)).containsExactly("2");
    }

    @Test
    void theCountsStayWithTheirSupplierAndTheirItems() throws SQLException {
        List<String> before = schema.rows("SELECT * FROM stock_count");

        schema.migrateTo("7");

        assertThat(schema.rows("SELECT * FROM stock_count")).isEqualTo(before).hasSize(1);
        assertThat(schema.rows("SELECT product_id, quantity FROM stock_count_item")).containsExactly(BOX_OF_TWELVE + "|7");
    }

    /** The next build stops asking for a name. The names already stored stay. */
    @Test
    void theNameOfAUserIsNoLongerRequired() throws SQLException {
        schema.migrateTo("7");

        assertThat(schema.rows("SELECT name FROM app_user")).containsExactly("Ana Teste");
        assertThat(schema.rows("SELECT table_name FROM information_schema.columns WHERE table_schema = '" + SCHEMA
                + "' AND column_name = 'name' AND is_nullable = 'YES' ORDER BY table_name"))
                .containsExactly("app_user", "manager_sign_up");
    }
}
