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

/** The manager sign-up (#50), over plain JDBC. */
@ApplicationScoped
public class ManagerSignUpRepository {

    // Served by the partial unique index app_user_one_manager (V1).
    private static final String MANAGER_EXISTS = "SELECT EXISTS (SELECT 1 FROM app_user WHERE role = 'manager')";

    // The single slot of the table: a new start replaces the pending sign-up,
    // and two concurrent starts cannot leave two rows.
    private static final String REPLACE_PENDING = "INSERT INTO manager_sign_up (slot, id, name, email, username,"
            + " password_hash, code_hash, started_at, expires_at, attempts)"
            + " VALUES (1, ?, ?, ?, ?, ?, ?, ?, ?, 0)"
            + " ON CONFLICT (slot) DO UPDATE SET id = EXCLUDED.id, name = EXCLUDED.name, email = EXCLUDED.email,"
            + " username = EXCLUDED.username, password_hash = EXCLUDED.password_hash,"
            + " code_hash = EXCLUDED.code_hash, started_at = EXCLUDED.started_at,"
            + " expires_at = EXCLUDED.expires_at, attempts = 0";

    private static final String COLUMNS =
            "id, name, email, username, password_hash, code_hash, started_at, expires_at, attempts";

    // Counts the attempt before the code is checked, in one statement, so
    // parallel confirmations cannot try more codes than the limit.
    private static final String COUNT_ATTEMPT = "UPDATE manager_sign_up SET attempts = attempts + 1"
            + " WHERE id = ? AND attempts < ? AND expires_at > ? RETURNING " + COLUMNS;

    private static final String FIND = "SELECT " + COLUMNS + " FROM manager_sign_up WHERE id = ?";

    // LANDMINE: ON CONFLICT DO NOTHING is what makes two concurrent
    // confirmations create one manager. The second INSERT waits for the first
    // transaction, then meets app_user_one_manager (V1) and inserts nothing,
    // without an error that would abort its transaction. It also inserts
    // nothing when the pending row is already gone.
    private static final String CREATE_MANAGER = "INSERT INTO app_user (id, username, email, name, role, active,"
            + " password_hash, created_at, updated_at)"
            + " SELECT id, username, email, name, 'manager', true, password_hash, ?, ? FROM manager_sign_up"
            + " WHERE id = ? ON CONFLICT DO NOTHING";

    private static final String DELETE_PENDING = "DELETE FROM manager_sign_up WHERE id = ?";

    private final DataSource dataSource;

    ManagerSignUpRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** Whether the manager exists, active or not: either way the sign-up is closed. */
    public boolean managerExists() {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(MANAGER_EXISTS);
                ResultSet row = statement.executeQuery()) {
            return row.next() && row.getBoolean(1);
        } catch (SQLException e) {
            throw failure("check whether the manager exists", e);
        }
    }

    /** Stores the sign-up as the pending one, with no attempts, in place of any other. */
    @Transactional
    public void replacePending(PendingSignUp signUp) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(REPLACE_PENDING)) {
            insert.setObject(1, signUp.id());
            insert.setString(2, signUp.name());
            insert.setString(3, signUp.email());
            insert.setString(4, signUp.username());
            insert.setString(5, signUp.passwordHash());
            insert.setString(6, signUp.codeHash());
            insert.setTimestamp(7, Timestamp.from(signUp.startedAt()));
            insert.setTimestamp(8, Timestamp.from(signUp.expiresAt()));
            insert.executeUpdate();
        } catch (SQLException e) {
            throw failure("store the pending sign-up", e);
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
    public Optional<PendingSignUp> countAttempt(UUID id, int maxAttempts, Instant now) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(COUNT_ATTEMPT)) {
            update.setObject(1, id);
            update.setInt(2, maxAttempts);
            update.setTimestamp(3, Timestamp.from(now));
            return single(update);
        } catch (SQLException e) {
            throw failure("count a sign-up attempt", e);
        }
    }

    public Optional<PendingSignUp> find(UUID id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(FIND)) {
            select.setObject(1, id);
            return single(select);
        } catch (SQLException e) {
            throw failure("read the pending sign-up", e);
        }
    }

    /**
     * Turns the pending sign-up into the manager and deletes it, in one transaction.
     *
     * @return false, and nothing changed, when the manager exists or the
     *         sign-up is gone: another confirmation won
     */
    @Transactional
    public boolean createManager(UUID id, Instant now) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert = connection.prepareStatement(CREATE_MANAGER)) {
                insert.setTimestamp(1, Timestamp.from(now));
                insert.setTimestamp(2, Timestamp.from(now));
                insert.setObject(3, id);
                if (insert.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement delete = connection.prepareStatement(DELETE_PENDING)) {
                delete.setObject(1, id);
                delete.executeUpdate();
            }
            return true;
        } catch (SQLException e) {
            throw failure("create the manager", e);
        }
    }

    private static Optional<PendingSignUp> single(PreparedStatement statement) throws SQLException {
        try (ResultSet row = statement.executeQuery()) {
            if (!row.next()) {
                return Optional.empty();
            }
            return Optional.of(new PendingSignUp(row.getObject("id", UUID.class), row.getString("name"),
                    row.getString("email"), row.getString("username"), row.getString("password_hash"),
                    row.getString("code_hash"), row.getTimestamp("started_at").toInstant(),
                    row.getTimestamp("expires_at").toInstant(), row.getInt("attempts")));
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
