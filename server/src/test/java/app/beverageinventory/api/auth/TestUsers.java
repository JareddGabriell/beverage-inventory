package app.beverageinventory.api.auth;

import app.beverageinventory.service.auth.PasswordHashes;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Inserts users for the login tests and deletes them after each test. The
 * rows are committed, because the server reads them in its own transaction.
 * Deleting matters: the database allows one manager in the whole table. The
 * password resets, staff invites and refresh token families of the users go
 * first, because they reference them.
 *
 * <p>Test data is invented (security.md). Passwords are random and passed as
 * parameters (testing.md); the stored hash is bcrypt, from the server's own
 * PasswordHashes, as sign-up will store it.
 */
public final class TestUsers implements AutoCloseable {

    /** The name of every user created here, as an account from before #122 has one. No answer may carry it. */
    public static final String NAME = "Test User";

    private final DataSource dataSource;
    private final PasswordHashes hashes;
    private final List<UUID> created = new ArrayList<>();

    TestUsers(DataSource dataSource, PasswordHashes hashes) {
        this.dataSource = dataSource;
        this.hashes = hashes;
    }

    /** For the *IT tests outside this package. */
    public static TestUsers open(DataSource dataSource, PasswordHashes hashes) {
        return new TestUsers(dataSource, hashes);
    }

    public static String randomPassword() {
        return UUID.randomUUID().toString();
    }

    /** A username no other test uses, so the login limit of one test does not reach another. */
    public static String uniqueUsername(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    public UUID create(String username, String password, String role, boolean active) throws SQLException {
        return create(username, password, role, active, null);
    }

    /** A user with an email, such as the manager of a password reset (#51). */
    public UUID create(String username, String password, String role, boolean active, String email)
            throws SQLException {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO app_user (id, username, email, name, role, active, password_hash,"
                                + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            insert.setObject(1, id);
            insert.setString(2, username);
            insert.setString(3, email);
            insert.setString(4, NAME);
            insert.setString(5, role);
            insert.setBoolean(6, active);
            insert.setString(7, hashes.hash(password));
            insert.setTimestamp(8, Timestamp.from(now));
            insert.setTimestamp(9, Timestamp.from(now));
            insert.executeUpdate();
        }
        created.add(id);
        return id;
    }

    /** Deletes after the test a user that the server created, such as the manager of a sign-up. */
    public void deleteAfterwards(UUID id) {
        created.add(id);
    }

    public void deactivate(UUID id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(
                        "UPDATE app_user SET active = false, updated_at = now() WHERE id = ?")) {
            update.setObject(1, id);
            update.executeUpdate();
        }
    }

    @Override
    public void close() throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement tokens = connection.prepareStatement("DELETE FROM refresh_token WHERE family_id IN"
                        + " (SELECT id FROM refresh_token_family WHERE user_id = ?)");
                PreparedStatement families = connection.prepareStatement(
                        "DELETE FROM refresh_token_family WHERE user_id = ?");
                PreparedStatement resets = connection.prepareStatement("DELETE FROM password_reset WHERE user_id = ?");
                PreparedStatement invites = connection.prepareStatement("DELETE FROM staff_invite WHERE staff_id = ?");
                PreparedStatement users = connection.prepareStatement("DELETE FROM app_user WHERE id = ?")) {
            for (UUID id : created) {
                deleteRowsOf(resets, id);
                deleteRowsOf(invites, id);
                deleteRowsOf(tokens, id);
                deleteRowsOf(families, id);
                deleteRowsOf(users, id);
            }
        }
        created.clear();
    }

    private static void deleteRowsOf(PreparedStatement delete, UUID user) throws SQLException {
        delete.setObject(1, user);
        delete.executeUpdate();
    }
}
