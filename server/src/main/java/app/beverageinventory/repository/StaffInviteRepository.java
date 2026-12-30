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

/** Staff invites (#52), over plain JDBC: staff_invite (V6) and the app_user row a reset changes. */
@ApplicationScoped
public class StaffInviteRepository {

    // Expired invites are deleted when a new one is stored, so their lookups
    // are free again and the table holds only the few pending invites. One
    // with a sign-up whose email code still works stays until that code expires
    // too (#137): the sign-up goes with its invite.
    private static final String DELETE_EXPIRED = "DELETE FROM staff_invite i WHERE i.expires_at <= ?"
            + " AND NOT EXISTS (SELECT 1 FROM staff_sign_up s WHERE s.invite_id = i.id AND s.expires_at > ?)";

    private static final String DELETE_PENDING_RESET = "DELETE FROM staff_invite WHERE staff_id = ?";

    // Nothing is inserted when the lookup is taken, or when a concurrent
    // creation stored a reset invite for the same staff member: the service
    // draws another code and tries again.
    private static final String INSERT = "INSERT INTO staff_invite"
            + " (id, lookup, secret_hash, staff_id, created_at, expires_at, attempts)"
            + " VALUES (?, ?, ?, ?, ?, ?, 0) ON CONFLICT DO NOTHING";

    // Counts the attempt before the secret is checked, in one statement, so
    // parallel checks cannot try more secrets than the limit. A reset invite
    // counts only while its staff member is active.
    private static final String COUNT_ATTEMPT = "WITH counted AS ("
            + " UPDATE staff_invite i SET attempts = i.attempts + 1"
            + " WHERE i.lookup = ? AND i.attempts < ? AND i.expires_at > ?"
            + " AND (i.staff_id IS NULL OR EXISTS (SELECT 1 FROM app_user u"
            + " WHERE u.id = i.staff_id AND u.role = 'staff' AND u.active))"
            + " RETURNING i.id, i.secret_hash, i.expires_at, i.staff_id)"
            + " SELECT c.id, c.secret_hash, c.expires_at, c.staff_id, u.username"
            + " FROM counted c LEFT JOIN app_user u ON u.id = c.staff_id";

    private static final String GIVE_BACK_ATTEMPT =
            "UPDATE staff_invite SET attempts = attempts - 1 WHERE id = ? AND attempts > 0";

    // LANDMINE: the count of deleted rows is what makes a code work once. Of
    // two redeems with the right code, the second DELETE waits for the first
    // transaction, then finds no row and deletes nothing, so the second redeem
    // is refused. A replaced invite is a new row with a new id, so the old id
    // matches nothing either. Do not split this into a SELECT and a DELETE.
    private static final String DELETE_USED_RESET = "DELETE FROM staff_invite WHERE id = ? AND staff_id = ?";

    private static final String STORE_NEW_HASH = "UPDATE app_user SET password_hash = ?, updated_at = ?"
            + " WHERE id = ? AND role = 'staff' AND active";

    private static final String REVOKE_FAMILIES =
            "UPDATE refresh_token_family SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL";

    private final DataSource dataSource;

    StaffInviteRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * Stores a new invite with no attempts, after deleting the expired ones
     * and, for a reset invite, the pending one of the staff member.
     *
     * @param staffId null for a new-staff invite
     * @return false, and nothing changed, when the lookup is taken
     */
    @Transactional
    public boolean store(UUID id, String lookup, String secretHash, UUID staffId, Instant now, Instant expiresAt) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement expired = connection.prepareStatement(DELETE_EXPIRED)) {
                expired.setTimestamp(1, Timestamp.from(now));
                expired.setTimestamp(2, Timestamp.from(now));
                expired.executeUpdate();
            }
            if (staffId != null) {
                try (PreparedStatement pending = connection.prepareStatement(DELETE_PENDING_RESET)) {
                    pending.setObject(1, staffId);
                    pending.executeUpdate();
                }
            }
            try (PreparedStatement insert = connection.prepareStatement(INSERT)) {
                insert.setObject(1, id);
                insert.setString(2, lookup);
                insert.setString(3, secretHash);
                insert.setObject(4, staffId);
                insert.setTimestamp(5, Timestamp.from(now));
                insert.setTimestamp(6, Timestamp.from(expiresAt));
                return insert.executeUpdate() == 1;
            }
        } catch (SQLException e) {
            throw failure("store a staff invite", e);
        }
    }

    /**
     * Counts one more attempt on the invite with this lookup, while it has
     * fewer than {@code maxAttempts}, has not expired and, for a reset invite,
     * its staff member is active.
     *
     * @return the invite; empty, and nothing changed, otherwise
     */
    @Transactional
    public Optional<PendingInvite> countAttempt(String lookup, int maxAttempts, Instant now) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(COUNT_ATTEMPT)) {
            update.setString(1, lookup);
            update.setInt(2, maxAttempts);
            update.setTimestamp(3, Timestamp.from(now));
            try (ResultSet row = update.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new PendingInvite(row.getObject("id", UUID.class), row.getString("secret_hash"),
                        row.getTimestamp("expires_at").toInstant(), row.getObject("staff_id", UUID.class),
                        row.getString("username")));
            }
        } catch (SQLException e) {
            throw failure("count a staff invite attempt", e);
        }
    }

    /** Takes back the attempt counted on an invite whose secret was right. */
    @Transactional
    public void giveBackAttempt(UUID id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(GIVE_BACK_ATTEMPT)) {
            update.setObject(1, id);
            update.executeUpdate();
        } catch (SQLException e) {
            throw failure("give back a staff invite attempt", e);
        }
    }

    /**
     * Uses a reset invite, in one transaction: deletes it, sets the new
     * password hash of its active staff member and revokes every refresh token
     * family of that member.
     *
     * @return false when the invite is gone, or its staff
     *         member is no longer active; the password is then unchanged
     */
    @Transactional
    public boolean redeemReset(PendingInvite invite, String passwordHash, Instant now) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement delete = connection.prepareStatement(DELETE_USED_RESET)) {
                delete.setObject(1, invite.id());
                delete.setObject(2, invite.staffId());
                if (delete.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement update = connection.prepareStatement(STORE_NEW_HASH)) {
                update.setString(1, passwordHash);
                update.setTimestamp(2, Timestamp.from(now));
                update.setObject(3, invite.staffId());
                if (update.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement revoke = connection.prepareStatement(REVOKE_FAMILIES)) {
                revoke.setTimestamp(1, Timestamp.from(now));
                revoke.setObject(2, invite.staffId());
                revoke.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            throw failure("redeem a reset invite", e);
        }
    }

    /**
     * ProblemDetailsMapper and the log find the SQLException in the causes and
     * log its SQL state, not its message (observability.md).
     */
    private static IllegalStateException failure(String action, SQLException e) {
        return new IllegalStateException("Could not " + action, e);
    }
}
