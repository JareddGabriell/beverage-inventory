package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.eclipse.microprofile.config.ConfigProvider;
import org.junit.jupiter.api.Test;

/**
 * Flyway is the only owner of the schema (server-architecture.md). Dev Services
 * switches Hibernate to drop-and-create in the dev and test profiles unless
 * the strategy is set explicitly, so these tests run in the test profile, where
 * the override would happen.
 */
@QuarkusTest
class HibernateSchemaIT {

    @Inject
    DataSource dataSource;

    @Test
    void schemaManagementStrategyIsNone() {
        String strategy = ConfigProvider.getConfig()
                .getValue("quarkus.hibernate-orm.schema-management.strategy", String.class);

        assertThat(strategy).isEqualTo("none");
    }

    @Test
    void hibernateCreatesNoTableForAnEntity() throws SQLException {
        assertThat(tableExists(SchemaProbeEntity.TABLE))
                .as("table of an entity that has no Flyway migration")
                .isFalse();
    }

    private boolean tableExists(String table) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(
                        "SELECT 1 FROM information_schema.tables WHERE table_name = ?")) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        }
    }
}
