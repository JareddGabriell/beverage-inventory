package app.beverageinventory.repository;

import jakarta.enterprise.context.ApplicationScoped;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Reads app_user (V1) for login, over plain JDBC: login reads four columns of
 * one row, and needs no entity.
 */
@ApplicationScoped
public class UserRepository {

    private static final String FIND_CREDENTIALS =
            "SELECT id, name, role, active, password_hash FROM app_user WHERE lower(username) = lower(?)";

    private final DataSource dataSource;

    UserRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * The user with this username, whatever its case, like the unique index
     * app_user_username_key on {@code lower(username)}, which serves the query.
     */
    public Optional<UserCredentials> findCredentials(String username) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement statement = connection.prepareStatement(FIND_CREDENTIALS)) {
            statement.setString(1, username);
            try (ResultSet row = statement.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                return Optional.of(new UserCredentials(row.getObject("id", UUID.class), row.getString("name"),
                        row.getString("role"),
                        row.getBoolean("active"), row.getString("password_hash")));
            }
        } catch (SQLException e) {
            // ProblemDetailsMapper finds the SQLException in the causes and
            // logs its SQL state, not its message (observability.md).
            throw new IllegalStateException("Could not read the credentials of a user", e);
        }
    }
}
