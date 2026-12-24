package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.AT;
import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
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
 * Constraints of staff_invite (#52): the lookup, the first 4 characters of
 * the code, finds one invite; a staff member has at most one pending reset
 * invite, and any number of new-staff invites may be pending. Each test runs
 * in a transaction that is rolled back.
 */
@QuarkusTest
class StaffInviteSchemaIT {

    private static final Instant EXPIRES = AT.plus(Duration.ofDays(3));

    @Inject
    DataSource dataSource;

    private SchemaRows rows;
    private UUID staff;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
        staff = rows.staff("invite-staff");
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void acceptsSeveralNewStaffInvitesAndOneResetInvite() {
        assertThatCode(() -> {
            rows.staffInvite("AAAA", null, AT, EXPIRES, 0);
            rows.staffInvite("BBBB", null, AT, EXPIRES, 0);
            rows.staffInvite("CCCC", staff, AT, EXPIRES, 0);
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsTwoInvitesWithTheSameLookup() throws SQLException {
        rows.staffInvite("AAAA", null, AT, EXPIRES, 0);

        assertRejected(UNIQUE, "staff_invite_lookup_key", () -> rows.staffInvite("AAAA", null, AT, EXPIRES, 0));
    }

    @Test
    void rejectsASecondResetInviteForTheSameStaffMember() throws SQLException {
        rows.staffInvite("AAAA", staff, AT, EXPIRES, 0);

        assertRejected(UNIQUE, "staff_invite_staff_id_key", () -> rows.staffInvite("BBBB", staff, AT, EXPIRES, 0));
    }

    @Test
    void rejectsAResetInviteForAnUnknownUser() {
        assertRejected(FOREIGN_KEY, "staff_invite_staff_fk",
                () -> rows.staffInvite("AAAA", UUID.randomUUID(), AT, EXPIRES, 0));
    }

    @Test
    void rejectsALookupOfAnotherLength() {
        assertRejected(CHECK, "staff_invite_lookup_check", () -> rows.staffInvite("AAA", null, AT, EXPIRES, 0));
    }

    @Test
    void rejectsALookupOutsideTheAlphabet() {
        // The service stores the lookup normalized: upper case, base32 only.
        assertRejected(CHECK, "staff_invite_lookup_check", () -> rows.staffInvite("aaa1", null, AT, EXPIRES, 0));
    }

    @Test
    void rejectsAnExpiryThatIsNotAfterTheCreation() {
        assertRejected(CHECK, "staff_invite_expiry_check", () -> rows.staffInvite("AAAA", null, AT, AT, 0));
    }

    @Test
    void rejectsANegativeCountOfAttempts() {
        assertRejected(CHECK, "staff_invite_attempts_check", () -> rows.staffInvite("AAAA", null, AT, EXPIRES, -1));
    }
}
