package app.beverageinventory.repository;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/** The staff sign-up (#137), over plain JDBC: staff_sign_up (V9), its invite and the account it creates. */
@ApplicationScoped
public class StaffSignUpRepository {

    // Served by the unique indexes of V1 on lower(username) and lower(email).
    private static final String FIND_TAKEN = "SELECT"
            + " EXISTS (SELECT 1 FROM app_user WHERE lower(username) = lower(?)) AS username_taken,"
            + " EXISTS (SELECT 1 FROM app_user WHERE lower(email) = lower(?)) AS email_taken";

    // LANDMINE: a start and a confirmation lock the invite before they touch
    // its sign-up. That makes the invite work once, makes a start and a
    // confirmation at the same time run one after the other, and, always in
    // this order, keeps them out of a deadlock.
    private static final String LOCK_INVITE =
            "SELECT emails_sent FROM staff_invite WHERE id = ? AND staff_id IS NULL FOR UPDATE";

    private static final String COUNT_EMAIL = "UPDATE staff_invite SET emails_sent = emails_sent + 1 WHERE id = ?";

    // The same id under another invite: a phone that got a new invite. Only
    // its last start counts.
    private static final String DELETE_SAME_ID = "DELETE FROM staff_sign_up WHERE id = ? AND invite_id <> ?";

    private static final String REPLACE_PENDING = "INSERT INTO staff_sign_up (invite_id, id, username, email,"
            + " password_hash, code_hash, started_at, expires_at, attempts)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0)"
            + " ON CONFLICT (invite_id) DO UPDATE SET id = EXCLUDED.id, username = EXCLUDED.username,"
            + " email = EXCLUDED.email, password_hash = EXCLUDED.password_hash,"
            + " code_hash = EXCLUDED.code_hash, started_at = EXCLUDED.started_at,"
            + " expires_at = EXCLUDED.expires_at, attempts = 0";

    private static final String COLUMNS =
            "invite_id, id, username, email, password_hash, code_hash, started_at, expires_at, attempts";

    // Counts the attempt before the code is checked, in one statement, so
    // parallel confirmations cannot try more codes than the limit.
    private static final String COUNT_ATTEMPT = "UPDATE staff_sign_up SET attempts = attempts + 1"
            + " WHERE id = ? AND attempts < ? AND expires_at > ? RETURNING " + COLUMNS;

    private static final String FIND = "SELECT " + COLUMNS + " FROM staff_sign_up WHERE id = ?";

    // The code hash in the condition refuses a code that a new start replaced
    // after it was checked.
    private static final String DELETE_CONFIRMED = "DELETE FROM staff_sign_up WHERE id = ? AND code_hash = ?";

    private static final String DELETE_INVITE = "DELETE FROM staff_invite WHERE id = ?";

    private static final String INSERT_STAFF = "INSERT INTO app_user"
            + " (id, username, email, role, active, password_hash, created_at, updated_at)"
            + " VALUES (?, ?, ?, 'staff', true, ?, ?, ?) ON CONFLICT DO NOTHING";

    private final DataSource dataSource;

    StaffSignUpRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** What became of a start: only {@link #STORED} may send its email. */
    public enum StartOutcome {
        STORED,
        /** The invite has sent all the emails it may. */
        NO_EMAIL_LEFT,
        /** A confirmation used the invite meanwhile. */
        INVITE_GONE
    }

    /** The field another user already has, whatever its case; the username when both are taken. */
    public Optional<AccountField> findTaken(String username, String email) {
        try (Connection connection = dataSource.getConnection()) {
            return findTaken(connection, username, email);
        } catch (SQLException e) {
            throw failure("check whether an account is taken", e);
        }
    }

    /**
     * Counts one more email of the invite, while it has sent fewer than
     * {@code maxEmails}, and stores the sign-up as its pending one, with no
     * attempts, in place of any other. Nothing changes otherwise.
     */
    @Transactional
    public StartOutcome replacePending(PendingStaffSignUp signUp, int maxEmails) {
        try (Connection connection = dataSource.getConnection()) {
            Optional<Integer> emailsSent = lockInvite(connection, signUp.inviteId());
            if (emailsSent.isEmpty()) {
                return StartOutcome.INVITE_GONE;
            }
            if (emailsSent.get() >= maxEmails) {
                return StartOutcome.NO_EMAIL_LEFT;
            }
            update(connection, COUNT_EMAIL, signUp.inviteId());
            update(connection, DELETE_SAME_ID, signUp.id(), signUp.inviteId());
            update(connection, REPLACE_PENDING, signUp.inviteId(), signUp.id(), signUp.username(), signUp.email(),
                    signUp.passwordHash(), signUp.codeHash(), Timestamp.from(signUp.startedAt()),
                    Timestamp.from(signUp.expiresAt()));
            return StartOutcome.STORED;
        } catch (SQLException e) {
            throw failure("store the pending staff sign-up", e);
        }
    }

    /**
     * Counts one more attempt on the pending sign-up, while it has fewer than
     * {@code maxAttempts} and has not expired.
     *
     * @return the sign-up with its new count; empty, and nothing changed, when
     *         it does not exist, has expired or has used up its attempts
     */
    @Transactional
    public Optional<PendingStaffSignUp> countAttempt(UUID id, int maxAttempts, Instant now) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(COUNT_ATTEMPT)) {
            bind(update, id, maxAttempts, Timestamp.from(now));
            return single(update);
        } catch (SQLException e) {
            throw failure("count a staff sign-up attempt", e);
        }
    }

    public Optional<PendingStaffSignUp> find(UUID id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(FIND)) {
            bind(select, id);
            return single(select);
        } catch (SQLException e) {
            throw failure("read the pending staff sign-up", e);
        }
    }

    /**
     * Turns the pending sign-up into an active staff account and uses its
     * invite up, in one transaction.
     *
     * @return false, and nothing changed, when the sign-up with this code is
     *         gone: another confirmation used it, or a new start replaced it
     * @throws AccountFieldInUseException when the username or the email was
     *                                    taken meanwhile, and nothing changed
     */
    @Transactional
    public boolean createStaff(PendingStaffSignUp signUp, Instant now) {
        try (Connection connection = dataSource.getConnection()) {
            if (lockInvite(connection, signUp.inviteId()).isEmpty()
                    || update(connection, DELETE_CONFIRMED, signUp.id(), signUp.codeHash()) == 0) {
                return false;
            }
            update(connection, DELETE_INVITE, signUp.inviteId());
            Timestamp at = Timestamp.from(now);
            if (update(connection, INSERT_STAFF, signUp.id(), signUp.username(), signUp.email(),
                    signUp.passwordHash(), at, at) == 0) {
                // Either exception rolls the transaction back, so the invite is pending again.
                throw findTaken(connection, signUp.username(), signUp.email())
                        .<RuntimeException>map(AccountFieldInUseException::new)
                        .orElseGet(() -> new IllegalStateException("The id of a staff sign-up is in use"));
            }
            return true;
        } catch (SQLException e) {
            throw failure("create a staff account", e);
        }
    }

    /** The emails the new-staff invite has sent, with its row locked; empty when it is gone. */
    private static Optional<Integer> lockInvite(Connection connection, UUID inviteId) throws SQLException {
        try (PreparedStatement select = connection.prepareStatement(LOCK_INVITE)) {
            bind(select, inviteId);
            try (ResultSet row = select.executeQuery()) {
                return row.next() ? Optional.of(row.getInt("emails_sent")) : Optional.empty();
            }
        }
    }

    private static Optional<AccountField> findTaken(Connection connection, String username, String email)
            throws SQLException {
        try (PreparedStatement select = connection.prepareStatement(FIND_TAKEN)) {
            bind(select, username, email);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                if (row.getBoolean("username_taken")) {
                    return Optional.of(AccountField.USERNAME);
                }
                return row.getBoolean("email_taken") ? Optional.of(AccountField.EMAIL) : Optional.empty();
            }
        }
    }

    private static int update(Connection connection, String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        }
    }

    private static void bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            statement.setObject(i + 1, parameters[i]);
        }
    }

    private static Optional<PendingStaffSignUp> single(PreparedStatement statement) throws SQLException {
        try (ResultSet row = statement.executeQuery()) {
            if (!row.next()) {
                return Optional.empty();
            }
            return Optional.of(new PendingStaffSignUp(row.getObject("invite_id", UUID.class),
                    row.getObject("id", UUID.class), row.getString("username"), row.getString("email"),
                    row.getString("password_hash"), row.getString("code_hash"),
                    row.getTimestamp("started_at").toInstant(), row.getTimestamp("expires_at").toInstant(),
                    row.getInt("attempts")));
        }
    }

    /**
     * ProblemDetailsMapper finds the SQLException in the causes and logs its
     * SQL state, not its message (observability.md).
     */
    private static IllegalStateException failure(String action, SQLException e) {
        return new IllegalStateException("Could not " + action, e);
    }
}
