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
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationState;
import org.junit.jupiter.api.Test;

/**
 * The Flyway migrations apply at startup on the empty database that Dev
 * Services creates, and produce the tables of the MVP data model (#44).
 */
@QuarkusTest
class SchemaMigrationIT {

    @Inject
    Flyway flyway;

    @Inject
    DataSource dataSource;

    @Test
    void everyMigrationAppliesOnAnEmptyDatabase() {
        MigrationInfo current = flyway.info().current();
        MigrationInfo[] all = flyway.info().all();

        assertThat(current).as("current migration").isNotNull();
        assertThat(current.getVersion()).as("the latest migration").isEqualTo(all[all.length - 1].getVersion());
        assertThat(all).extracting(MigrationInfo::getState).containsOnly(MigrationState.SUCCESS);
        assertThat(flyway.info().pending()).as("pending migrations").isEmpty();
    }

    @Test
    void theMigrationCreatesTheTablesOfTheDataModel() throws SQLException {
        assertThat(publicTables())
                .contains("app_user", "supplier", "product", "stock_count", "stock_count_item",
                        "refresh_token_family", "refresh_token", "staff_invite",
                        "stock_count_edit", "supplier_order", "supplier_order_item", "restaurant_settings",
                        "staff_sign_up")
                .doesNotContain("count", "count_item");
    }

    private List<String> publicTables() throws SQLException {
        List<String> tables = new ArrayList<>();
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet result = statement.executeQuery(
                        "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'")) {
            while (result.next()) {
                tables.add(result.getString(1));
            }
        }
        return tables;
    }
}
