package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.AT;
import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Constraints of manager_sign_up (#50): at most one pending sign-up, in slot
 * 1, which a new start replaces. Each test runs in a transaction that is rolled back.
 */
@QuarkusTest
class ManagerSignUpSchemaIT {

    private static final Instant EXPIRES = AT.plus(Duration.ofMinutes(15));

    @Inject
    DataSource dataSource;

    private SchemaRows rows;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
        rows.update("DELETE FROM manager_sign_up");
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void acceptsOnePendingSignUp() {
        assertThatCode(() -> rows.managerSignUp(1, AT, EXPIRES, 0)).doesNotThrowAnyException();
    }

    @Test
    void rejectsASecondPendingSignUp() throws SQLException {
        rows.managerSignUp(1, AT, EXPIRES, 0);

        assertRejected(UNIQUE, "manager_sign_up_pkey", () -> rows.managerSignUp(1, AT, EXPIRES, 0));
    }

    @Test
    void rejectsAnySlotButOne() {
        assertRejected(CHECK, "manager_sign_up_slot_check", () -> rows.managerSignUp(2, AT, EXPIRES, 0));
    }

    @Test
    void rejectsAnExpiryThatIsNotAfterTheStart() {
        assertRejected(CHECK, "manager_sign_up_expiry_check", () -> rows.managerSignUp(1, AT, AT, 0));
    }

    @Test
    void rejectsANegativeCountOfAttempts() {
        assertRejected(CHECK, "manager_sign_up_attempts_check", () -> rows.managerSignUp(1, AT, EXPIRES, -1));
    }
}
