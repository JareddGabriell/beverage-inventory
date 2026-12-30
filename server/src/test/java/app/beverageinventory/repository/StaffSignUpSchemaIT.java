package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.AT;
import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThat;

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
 * Constraints of staff_sign_up and of the email count of staff_invite (V9,
 * #137): one pending sign-up per invite, gone with it. Each test runs in a
 * transaction that is rolled back.
 */
@QuarkusTest
class StaffSignUpSchemaIT {

    private static final Instant EXPIRES = AT.plus(Duration.ofMinutes(15));

    @Inject
    DataSource dataSource;

    private SchemaRows rows;
    private UUID invite;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
        invite = rows.staffInvite("AAAA", null, AT, AT.plus(Duration.ofDays(3)), 0);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void anInviteHasSentNoEmailAtFirst() throws SQLException {
        assertThat(rows.longValue("SELECT emails_sent FROM staff_invite WHERE id = ?", invite)).isZero();
    }

    @Test
    void rejectsASecondSignUpOfOneInvite() throws SQLException {
        rows.staffSignUp(invite, UUID.randomUUID(), AT, EXPIRES, 0);

        assertRejected(UNIQUE, "staff_sign_up_pkey",
                () -> rows.staffSignUp(invite, UUID.randomUUID(), AT, EXPIRES, 0));
    }

    @Test
    void rejectsTwoSignUpsWithTheSameId() throws SQLException {
        UUID id = UUID.randomUUID();
        UUID other = rows.staffInvite("BBBB", null, AT, AT.plus(Duration.ofDays(3)), 0);
        rows.staffSignUp(invite, id, AT, EXPIRES, 0);

        assertRejected(UNIQUE, "staff_sign_up_id_key", () -> rows.staffSignUp(other, id, AT, EXPIRES, 0));
    }

    @Test
    void rejectsASignUpWithoutItsInvite() {
        assertRejected(FOREIGN_KEY, "staff_sign_up_invite_fk",
                () -> rows.staffSignUp(UUID.randomUUID(), UUID.randomUUID(), AT, EXPIRES, 0));
    }

    @Test
    void theSignUpGoesWithItsInvite() throws SQLException {
        rows.staffSignUp(invite, UUID.randomUUID(), AT, EXPIRES, 0);

        rows.update("DELETE FROM staff_invite WHERE id = ?", invite);

        assertThat(rows.longValue("SELECT count(*) FROM staff_sign_up WHERE invite_id = ?", invite)).isZero();
    }

    @Test
    void rejectsAnExpiryThatIsNotAfterTheStart() {
        assertRejected(CHECK, "staff_sign_up_expiry_check",
                () -> rows.staffSignUp(invite, UUID.randomUUID(), AT, AT, 0));
    }

    @Test
    void rejectsNegativeCounts() throws SQLException {
        // One statement per transaction may fail: the savepoint keeps the second one usable.
        rows.update("SAVEPOINT before_the_counts");
        assertRejected(CHECK, "staff_sign_up_attempts_check",
                () -> rows.staffSignUp(invite, UUID.randomUUID(), AT, EXPIRES, -1));
        rows.update("ROLLBACK TO SAVEPOINT before_the_counts");

        assertRejected(CHECK, "staff_invite_emails_sent_check",
                () -> rows.update("UPDATE staff_invite SET emails_sent = -1 WHERE id = ?", invite));
    }
}
