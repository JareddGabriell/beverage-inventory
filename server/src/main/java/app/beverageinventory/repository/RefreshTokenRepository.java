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

/**
 * refresh_token_family and refresh_token (V2), over plain JDBC. Tokens are
 * found by the SHA-256 of their value; the value itself is never stored.
 */
@ApplicationScoped
public class RefreshTokenRepository {

    private static final String FIND = "SELECT t.id, t.family_id, f.user_id, u.username, u.role, u.active,"
            + " t.expires_at, t.used_at, f.revoked_at IS NOT NULL AS revoked"
            + " FROM refresh_token t"
            + " JOIN refresh_token_family f ON f.id = t.family_id"
            + " JOIN app_user u ON u.id = f.user_id"
            + " WHERE t.token_hash = ?";

    private static final String INSERT_FAMILY =
            "INSERT INTO refresh_token_family (id, user_id, created_at) VALUES (?, ?, ?)";

    private static final String INSERT_TOKEN =
            "INSERT INTO refresh_token (id, family_id, token_hash, issued_at, expires_at) VALUES (?, ?, ?, ?, ?)";

    // LANDMINE: the conditions make a token retire once, at the time of its
    // first rotation. Under READ COMMITTED, the second of two concurrent
    // UPDATEs waits for the first to commit, reads the row again, finds used_at
    // set and updates nothing; the service then decides again on the stored
    // state (within the grace window: rotate again). Without the conditions the
    // second would move used_at, so the grace window would start later than
    // the rotation, and a token of a revoked family could still be rotated.
    // Do not split this into a SELECT and an unconditional UPDATE.
    private static final String RETIRE = "UPDATE refresh_token SET used_at = ?"
            + " WHERE id = ? AND used_at IS NULL"
            + " AND NOT EXISTS (SELECT 1 FROM refresh_token_family f"
            + " WHERE f.id = refresh_token.family_id AND f.revoked_at IS NOT NULL)";

    // An insert of the next token only while the family is not revoked, for a
    // token rotated again within the grace window.
    private static final String INSERT_TOKEN_IF_NOT_REVOKED =
            "INSERT INTO refresh_token (id, family_id, token_hash, issued_at, expires_at)"
            + " SELECT ?, ?, ?, ?, ? WHERE NOT EXISTS (SELECT 1 FROM refresh_token_family f"
            + " WHERE f.id = ? AND f.revoked_at IS NOT NULL)";

    private static final String REVOKE =
            "UPDATE refresh_token_family SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL";

    private final DataSource dataSource;

    RefreshTokenRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Optional<StoredRefreshToken> find(byte[] tokenHash) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(FIND)) {
            statement.setBytes(1, tokenHash);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new StoredRefreshToken(
                        row.getObject("id", UUID.class),
                        row.getObject("family_id", UUID.class),
                        row.getObject("user_id", UUID.class),
                        row.getString("username"),
                        row.getString("role"),
                        row.getBoolean("active"),
                        row.getTimestamp("expires_at").toInstant(),
                        instantOrNull(row.getTimestamp("used_at")),
                        row.getBoolean("revoked")));
            }
        } catch (SQLException e) {
            throw failure("read a refresh token", e);
        }
    }

    /** Starts a family for the user with its first token. */
    @Transactional
    public void startFamily(UUID userId, byte[] tokenHash, Instant issuedAt, Instant expiresAt) {
        UUID familyId = UUID.randomUUID();
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement family = connection.prepareStatement(INSERT_FAMILY)) {
                family.setObject(1, familyId);
                family.setObject(2, userId);
                family.setTimestamp(3, Timestamp.from(issuedAt));
                family.executeUpdate();
            }
            insertToken(connection, familyId, tokenHash, issuedAt, expiresAt);
        } catch (SQLException e) {
            throw failure("start a refresh token family", e);
        }
    }

    /**
     * Retires the token and adds the next one of its family, in one
     * transaction.
     *
     * @return false, and nothing changed, when the token was already retired
     *         or its family revoked in the meantime: another refresh won
     */
    @Transactional
    public boolean rotate(StoredRefreshToken token, byte[] nextHash, Instant now, Instant nextExpiresAt) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement retire = connection.prepareStatement(RETIRE)) {
                retire.setTimestamp(1, Timestamp.from(now));
                retire.setObject(2, token.id());
                if (retire.executeUpdate() == 0) {
                    return false;
                }
            }
            insertToken(connection, token.familyId(), nextHash, now, nextExpiresAt);
            return true;
        } catch (SQLException e) {
            throw failure("rotate a refresh token", e);
        }
    }

    /**
     * Adds another next token to the family of a token that is already
     * retired, which stays retired.
     *
     * @return false, and nothing changed, when the family is revoked
     */
    @Transactional
    public boolean issueAgain(StoredRefreshToken token, byte[] nextHash, Instant now, Instant nextExpiresAt) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(INSERT_TOKEN_IF_NOT_REVOKED)) {
            insert.setObject(1, UUID.randomUUID());
            insert.setObject(2, token.familyId());
            insert.setBytes(3, nextHash);
            insert.setTimestamp(4, Timestamp.from(now));
            insert.setTimestamp(5, Timestamp.from(nextExpiresAt));
            insert.setObject(6, token.familyId());
            return insert.executeUpdate() == 1;
        } catch (SQLException e) {
            throw failure("issue another refresh token", e);
        }
    }

    /** Revokes the family; a family that is already revoked keeps its first revocation time. */
    @Transactional
    public void revokeFamily(UUID familyId, Instant now) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement revoke = connection.prepareStatement(REVOKE)) {
            revoke.setTimestamp(1, Timestamp.from(now));
            revoke.setObject(2, familyId);
            revoke.executeUpdate();
        } catch (SQLException e) {
            throw failure("revoke a refresh token family", e);
        }
    }

    private static Instant instantOrNull(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    private static void insertToken(Connection connection, UUID familyId, byte[] tokenHash, Instant issuedAt,
            Instant expiresAt) throws SQLException {
        try (PreparedStatement token = connection.prepareStatement(INSERT_TOKEN)) {
            token.setObject(1, UUID.randomUUID());
            token.setObject(2, familyId);
            token.setBytes(3, tokenHash);
            token.setTimestamp(4, Timestamp.from(issuedAt));
            token.setTimestamp(5, Timestamp.from(expiresAt));
            token.executeUpdate();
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
