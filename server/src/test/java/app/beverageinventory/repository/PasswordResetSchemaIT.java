package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.AT;
import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.PLACEHOLDER_HASH;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Constraints of password_reset (#51): at most one pending reset per user,
 * which a new start replaces, and only for a user that exists. Each test runs
 * in a transaction that is rolled back.
 */
@QuarkusTest
class PasswordResetSchemaIT {

    private static final Instant EXPIRES = AT.plus(Duration.ofMinutes(15));

    @Inject
    DataSource dataSource;

    private SchemaRows rows;
    private UUID user;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
        // A staff row: the one-manager index spans the table, and a manager
        // committed by another test class would collide. The schema does not
        // look at the role; the service resets only the manager's password.
        user = rows.user("reset-user", "reset-user@example.com", "staff", PLACEHOLDER_HASH);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void acceptsOnePendingResetForAUser() {
        assertThatCode(() -> rows.passwordReset(user, AT, EXPIRES, 0)).doesNotThrowAnyException();
    }

    @Test
    void rejectsASecondPendingResetForTheSameUser() throws SQLException {
        rows.passwordReset(user, AT, EXPIRES, 0);

        assertRejected(UNIQUE, "password_reset_pkey", () -> rows.passwordReset(user, AT, EXPIRES, 0));
    }

    @Test
    void rejectsAResetForAnUnknownUser() {
        assertRejected(FOREIGN_KEY, "password_reset_user_fk",
                () -> rows.passwordReset(UUID.randomUUID(), AT, EXPIRES, 0));
    }

    @Test
    void rejectsAnExpiryThatIsNotAfterTheStart() {
        assertRejected(CHECK, "password_reset_expiry_check", () -> rows.passwordReset(user, AT, AT, 0));
    }

    @Test
    void rejectsANegativeCountOfAttempts() {
        assertRejected(CHECK, "password_reset_attempts_check", () -> rows.passwordReset(user, AT, EXPIRES, -1));
    }
}
