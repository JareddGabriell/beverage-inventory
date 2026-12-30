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

/** The password reset by email (#51, #137), over plain JDBC: password_reset (V4) and the rows it changes. */
@ApplicationScoped
public class PasswordResetRepository {

    // Every active account with an email, whatever its role (#137). The email
    // is compared whatever its case, like the unique index app_user_email_key,
    // which serves the query.
    private static final String ACTIVE_USER = "lower(u.email) = lower(?) AND u.active";

    private static final String FIND_ACTIVE_USER =
            "SELECT u.id, u.email FROM app_user u WHERE " + ACTIVE_USER;

    // One pending reset per user: a new start replaces the code and its attempts.
    private static final String REPLACE_PENDING =
            "INSERT INTO password_reset (user_id, code_hash, started_at, expires_at, attempts) VALUES (?, ?, ?, ?, 0)"
            + " ON CONFLICT (user_id) DO UPDATE SET code_hash = EXCLUDED.code_hash,"
            + " started_at = EXCLUDED.started_at, expires_at = EXCLUDED.expires_at, attempts = 0";

    // Counts the attempt before the code is checked, in one statement, so
    // parallel confirmations cannot try more codes than the limit.
    private static final String COUNT_ATTEMPT = "UPDATE password_reset r SET attempts = r.attempts + 1"
            + " FROM app_user u WHERE u.id = r.user_id AND " + ACTIVE_USER
            + " AND r.attempts < ? AND r.expires_at > ? RETURNING r.user_id, u.username, u.role, r.code_hash";

    // LANDMINE: the code hash in the condition is what makes a code work once.
    // Of two confirmations with the right code, the second DELETE waits for
    // the first transaction, then finds no row and deletes nothing, and a code
    // replaced by a new start in the meantime matches no row either. Do not
    // turn this into a DELETE by user only, or a SELECT followed by a DELETE.
    private static final String DELETE_USED = "DELETE FROM password_reset WHERE user_id = ? AND code_hash = ?";

    // The manager can deactivate a staff member between the check of the code
    // and this update.
    private static final String STORE_NEW_HASH =
            "UPDATE app_user SET password_hash = ?, updated_at = ? WHERE id = ? AND active";

    private static final String REVOKE_FAMILIES =
            "UPDATE refresh_token_family SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL";

    private final DataSource dataSource;

    PasswordResetRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** The active user with this email, whatever its case; empty when there is none. */
    public Optional<UserContact> findActiveUser(String email) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(FIND_ACTIVE_USER)) {
            select.setString(1, email);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new UserContact(row.getObject("id", UUID.class), row.getString("email")));
            }
        } catch (SQLException e) {
            throw failure("find a user by email", e);
        }
    }

    /** Stores a new code for the user, with no attempts, in place of any pending one. */
    @Transactional
    public void replacePending(UUID userId, String codeHash, Instant startedAt, Instant expiresAt) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(REPLACE_PENDING)) {
            insert.setObject(1, userId);
            insert.setString(2, codeHash);
            insert.setTimestamp(3, Timestamp.from(startedAt));
            insert.setTimestamp(4, Timestamp.from(expiresAt));
            insert.executeUpdate();
        } catch (SQLException e) {
            throw failure("store a password reset", e);
        }
    }

    /**
     * Counts one more attempt on the pending reset of the active user with
     * this email, while it has fewer than {@code maxAttempts} and has not expired.
     *
     * @return the reset; empty, and nothing changed, when the address is of
     *         no active user, or the reset does not exist, has expired or
     *         has used up its attempts
     */
    @Transactional
    public Optional<PendingReset> countAttempt(String email, int maxAttempts, Instant now) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(COUNT_ATTEMPT)) {
            update.setString(1, email);
            update.setInt(2, maxAttempts);
            update.setTimestamp(3, Timestamp.from(now));
            try (ResultSet row = update.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PendingReset(row.getObject("user_id", UUID.class), row.getString("username"),
                        row.getString("role"), row.getString("code_hash")));
            }
        } catch (SQLException e) {
            throw failure("count a password reset attempt", e);
        }
    }

    /**
     * Uses the reset, in one transaction: deletes it, sets the new password
     * hash and revokes every refresh token family of the user.
     *
     * @return false, and nothing changed, when the reset with this code is
     *         gone: another confirmation used it, or a new start replaced it.
     *         Also false when the user is no longer active; the password is
     *         then unchanged
     */
    @Transactional
    public boolean complete(UUID userId, String codeHash, String passwordHash, Instant now) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement delete = connection.prepareStatement(DELETE_USED)) {
                delete.setObject(1, userId);
                delete.setString(2, codeHash);
                if (delete.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement update = connection.prepareStatement(STORE_NEW_HASH)) {
                update.setString(1, passwordHash);
                update.setTimestamp(2, Timestamp.from(now));
                update.setObject(3, userId);
                if (update.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement revoke = connection.prepareStatement(REVOKE_FAMILIES)) {
                revoke.setTimestamp(1, Timestamp.from(now));
                revoke.setObject(2, userId);
                revoke.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            throw failure("complete a password reset", e);
        }
    }

    /**
     * ProblemDetailsMapper and BackgroundTasks find the SQLException in the
     * causes and log its SQL state, not its message (observability.md).
     */
    private static IllegalStateException failure(String action, SQLException e) {
        return new IllegalStateException("Could not " + action, e);
    }
}
