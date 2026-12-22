package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.NOT_NULL;
import static app.beverageinventory.repository.SchemaRows.PLACEHOLDER_HASH;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Constraints of app_user (#44). Each test runs in a transaction that is rolled back. */
@QuarkusTest
class UserSchemaIT {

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
    void acceptsAManagerAndStaffWithoutEmail() {
        assertThatCode(() -> {
            rows.user("gerente", "gerente@example.com", "manager", PLACEHOLDER_HASH);
            rows.staff("ana");
            rows.staff("bruno");
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsAnUnknownRole() {
        assertRejected(CHECK, "app_user_role_check",
                () -> rows.user("ana", null, "admin", PLACEHOLDER_HASH));
    }

    @Test
    void rejectsAUsernameThatDiffersOnlyInCase() throws SQLException {
        rows.staff("Ana");

        assertRejected(UNIQUE, "app_user_username_key", () -> rows.staff("ana"));
    }

    @Test
    void rejectsADuplicateEmail() throws SQLException {
        rows.user("gerente", "gerente@example.com", "manager", PLACEHOLDER_HASH);

        assertRejected(UNIQUE, "app_user_email_key",
                () -> rows.user("ana", "gerente@example.com", "staff", PLACEHOLDER_HASH));
    }

    @Test
    void rejectsAnEmailThatDiffersOnlyInCase() throws SQLException {
        rows.user("gerente", "gerente@example.com", "manager", PLACEHOLDER_HASH);

        assertRejected(UNIQUE, "app_user_email_key",
                () -> rows.user("ana", "Gerente@Example.COM", "staff", PLACEHOLDER_HASH));
    }

    @Test
    void rejectsASecondManager() throws SQLException {
        rows.user("gerente", null, "manager", PLACEHOLDER_HASH);

        assertRejected(UNIQUE, "app_user_one_manager",
                () -> rows.user("outro", null, "manager", PLACEHOLDER_HASH));
    }

    @Test
    void rejectsAUserWithoutAPasswordHash() {
        assertRejected(NOT_NULL, "password_hash", () -> rows.user("ana", null, "staff", null));
    }

    @Test
    void rejectsAUserWithoutAnId() {
        assertRejected(NOT_NULL, "column \"id\"", () -> rows.update(
                "INSERT INTO app_user (username, name, role, active, password_hash, created_at, updated_at)"
                        + " VALUES ('ana', 'Ana', 'staff', true, ?, now(), now())", PLACEHOLDER_HASH));
    }
}
