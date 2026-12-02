package app.beverageinventory.api;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Proves that integration tests reach a real PostgreSQL, started by Quarkus
 * Dev Services through Testcontainers, and not a mock or an embedded database.
 */
@QuarkusTest
@Tag("integration")
class DatabaseIntegrationTest {

    @Inject
    DataSource dataSource;

    @Test
    void testDatabaseIsPostgresql18() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            DatabaseMetaData metaData = connection.getMetaData();

            assertThat(metaData.getDatabaseProductName()).isEqualTo("PostgreSQL");
            assertThat(metaData.getDatabaseMajorVersion()).isEqualTo(18);
        }
    }

    @Test
    void readinessReportsTheDatabaseUp() {
        given()
                .when().get("/q/health/ready")
                .then()
                .statusCode(200)
                .body("status", equalTo("UP"))
                .body("checks.find { it.name == 'Database connections health check' }.status",
                        equalTo("UP"));
    }
}
