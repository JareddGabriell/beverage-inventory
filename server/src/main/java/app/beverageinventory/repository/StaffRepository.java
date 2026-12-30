package app.beverageinventory.repository;

import app.beverageinventory.domain.StaffMember;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/** The staff accounts of app_user (V1) as the manager manages them (#52), over plain JDBC. */
@ApplicationScoped
public class StaffRepository {

    private static final String LIST =
            "SELECT id, username, active FROM app_user WHERE role = 'staff' ORDER BY lower(username)";

    private static final String ACTIVE_STATE = "SELECT active FROM app_user WHERE id = ? AND role = 'staff'";

    // Only an active staff member changes, so deactivating again moves
    // neither updated_at nor change_seq, and devices pull nothing new. The
    // email goes: emails are unique, and a person who comes back needs a new
    // account with the same address (#137).
    private static final String DEACTIVATE = "UPDATE app_user SET active = false, email = NULL, updated_at = ?"
            + " WHERE id = ? AND role = 'staff' AND active";

    private static final String REVOKE_FAMILIES =
            "UPDATE refresh_token_family SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL";

    private static final String DELETE_INVITES = "DELETE FROM staff_invite WHERE staff_id = ?";

    private final DataSource dataSource;

    StaffRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Every staff member, active or not, by username whatever its case; never the manager. */
    public List<StaffMember> list() {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(LIST);
                ResultSet row = select.executeQuery()) {
            List<StaffMember> staff = new ArrayList<>();
            while (row.next()) {
                staff.add(new StaffMember(row.getObject("id", UUID.class), row.getString("username"),
                        row.getBoolean("active")));
            }
            return staff;
        } catch (SQLException e) {
            throw failure("list the staff", e);
        }
    }

    /** Whether the staff member with this id is active; empty when no staff member has the id. */
    public Optional<Boolean> activeState(UUID id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(ACTIVE_STATE)) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                return row.next() ? Optional.of(row.getBoolean("active")) : Optional.empty();
            }
        } catch (SQLException e) {
            throw failure("read the state of a staff member", e);
        }
    }

    /**
     * Deactivates the staff member and clears the email, in one transaction, and revokes every
     * refresh token family and deletes the pending invite of the member, also
     * when the member was already inactive.
     *
     * @return false, and nothing changed, when no staff member has the id
     */
    @Transactional
    public boolean deactivate(UUID id, Instant now) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement update = connection.prepareStatement(DEACTIVATE)) {
                update.setTimestamp(1, Timestamp.from(now));
                update.setObject(2, id);
                if (update.executeUpdate() == 0 && !exists(connection, id)) {
                    return false;
                }
            }
            try (PreparedStatement revoke = connection.prepareStatement(REVOKE_FAMILIES)) {
                revoke.setTimestamp(1, Timestamp.from(now));
                revoke.setObject(2, id);
                revoke.executeUpdate();
            }
            try (PreparedStatement delete = connection.prepareStatement(DELETE_INVITES)) {
                delete.setObject(1, id);
                delete.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            throw failure("deactivate a staff member", e);
        }
    }

    private static boolean exists(Connection connection, UUID id) throws SQLException {
        try (PreparedStatement select = connection.prepareStatement(ACTIVE_STATE)) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                return row.next();
            }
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
