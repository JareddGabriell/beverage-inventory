package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

/**
 * Inserts rows of the V1 schema over plain JDBC, for the schema tests. Every
 * test works in one transaction that is rolled back on {@link #close()}, so tests do not see each other's rows: this matters
 * for the one-manager index, which spans the whole table.
 *
 * <p>Test data is invented (security.md). The password hash is a placeholder,
 * passed as a parameter (testing.md).
 */
final class SchemaRows implements AutoCloseable {

    static final String PLACEHOLDER_HASH = "placeholder-not-a-hash";
    static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");

    /** PostgreSQL SQL states of the violations the tests expect. */
    static final String NOT_NULL = "23502";
    static final String FOREIGN_KEY = "23503";
    static final String UNIQUE = "23505";
    static final String CHECK = "23514";

    private final Connection connection;

    private SchemaRows(Connection connection) {
        this.connection = connection;
    }

    static SchemaRows open(DataSource dataSource) throws SQLException {
        Connection connection = dataSource.getConnection();
        connection.setAutoCommit(false);
        return new SchemaRows(connection);
    }

    UUID user(String username, String email, String role, String passwordHash) throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO app_user (id, username, email, name, role, active, password_hash, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, true, ?, ?, ?)",
                id, username, email, "Test User", role, passwordHash, AT, AT);
        return id;
    }

    UUID staff(String username) throws SQLException {
        return user(username, null, "staff", PLACEHOLDER_HASH);
    }

    UUID supplier() throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO supplier (id, name, whatsapp, notes, updated_at) VALUES (?, ?, ?, ?, ?)",
                id, "Distribuidora Teste", null, null, AT);
        return id;
    }

    UUID product(UUID supplier, int unitsPerPackage, Integer minStock, Integer targetStock) throws SQLException {
        return product(supplier, "BOX", unitsPerPackage, minStock, targetStock);
    }

    UUID product(UUID supplier, String packageType, int unitsPerPackage, Integer minStock, Integer targetStock)
            throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO product (id, supplier_id, name, description, package_type, units_per_package, min_stock,"
                + " target_stock, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, supplier, "Refrigerante Teste 350 ml", null, packageType, unitsPerPackage, minStock, targetStock,
                AT);
        return id;
    }

    UUID product(UUID supplier) throws SQLException {
        return product(supplier, 6, 10, 24);
    }

    UUID stockCount(UUID supplier, UUID author, UUID sender) throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO stock_count (id, supplier_id, author_id, sender_id, counted_at) VALUES (?, ?, ?, ?, ?)",
                id, supplier, author, sender, AT);
        return id;
    }

    UUID stockCountItem(UUID stockCount, UUID product, int quantity) throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO stock_count_item (id, stock_count_id, product_id, quantity, note) VALUES (?, ?, ?, ?, ?)",
                id, stockCount, product, quantity, null);
        return id;
    }

    /** An edit of a count (#133); the old quantity is null for a product that the count did not have. */
    UUID countEdit(UUID stockCount, UUID product, UUID author, Integer oldQuantity, int newQuantity)
            throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO stock_count_edit (id, stock_count_id, product_id, author_id, sender_id, old_quantity,"
                + " new_quantity, edited_at) VALUES (?, ?, ?, ?, ?, CAST(? AS integer), ?, ?)",
                id, stockCount, product, author, author, oldQuantity, newQuantity, AT);
        return id;
    }

    UUID supplierOrder(UUID stockCount, UUID supplier, UUID author) throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO supplier_order (id, stock_count_id, supplier_id, author_id, sender_id, ordered_at,"
                + " message) VALUES (?, ?, ?, ?, ?, ?, 'Pedido de teste')",
                id, stockCount, supplier, author, author, AT);
        return id;
    }

    void supplierOrderItem(UUID order, UUID product, int packages, String packageType, int unitsPerPackage)
            throws SQLException {
        update("INSERT INTO supplier_order_item (supplier_order_id, product_id, packages, package_type,"
                + " units_per_package) VALUES (?, ?, ?, ?, ?)", order, product, packages, packageType,
                unitsPerPackage);
    }

    UUID refreshTokenFamily(UUID user) throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO refresh_token_family (id, user_id, created_at) VALUES (?, ?, ?)", id, user, AT);
        return id;
    }

    UUID refreshToken(UUID family, byte[] tokenHash, Instant issuedAt, Instant expiresAt) throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO refresh_token (id, family_id, token_hash, issued_at, expires_at) VALUES (?, ?, ?, ?, ?)",
                id, family, tokenHash, issuedAt, expiresAt);
        return id;
    }

    void managerSignUp(int slot, Instant startedAt, Instant expiresAt, int attempts) throws SQLException {
        update("INSERT INTO manager_sign_up (slot, id, name, email, username, password_hash, code_hash, started_at,"
                + " expires_at, attempts) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                slot, UUID.randomUUID(), "Test User", "gerente@example.com", "gerente", PLACEHOLDER_HASH,
                PLACEHOLDER_HASH, startedAt, expiresAt, attempts);
    }

    void passwordReset(UUID user, Instant startedAt, Instant expiresAt, int attempts) throws SQLException {
        update("INSERT INTO password_reset (user_id, code_hash, started_at, expires_at, attempts)"
                + " VALUES (?, ?, ?, ?, ?)", user, PLACEHOLDER_HASH, startedAt, expiresAt, attempts);
    }

    /** A staff invite (#52): {@code staff} is null for a new-staff invite, the staff member for a reset invite. */
    UUID staffInvite(String lookup, UUID staff, Instant createdAt, Instant expiresAt, int attempts)
            throws SQLException {
        UUID id = UUID.randomUUID();
        update("INSERT INTO staff_invite (id, lookup, secret_hash, staff_id, created_at, expires_at, attempts)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, lookup, PLACEHOLDER_HASH, staff, createdAt, expiresAt, attempts);
        return id;
    }

    /** The pending sign-up of a new-staff invite (#137). */
    void staffSignUp(UUID invite, UUID id, Instant startedAt, Instant expiresAt, int attempts) throws SQLException {
        update("INSERT INTO staff_sign_up (invite_id, id, username, email, password_hash, code_hash, started_at,"
                + " expires_at, attempts) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                invite, id, "equipe", "equipe@example.com", PLACEHOLDER_HASH, PLACEHOLDER_HASH, startedAt, expiresAt,
                attempts);
    }

    int update(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            return statement.executeUpdate();
        }
    }

    long longValue(String sql, Object... parameters) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new AssertionError("no row for " + sql);
                }
                return result.getLong(1);
            }
        }
    }

    /**
     * Asserts that the statement fails with the given SQL state, naming the
     * constraint (or column) in the message, so a test cannot pass on a
     * different violation than the one it is about.
     */
    static void assertRejected(String sqlState, String constraintOrColumn, ThrowingCallable statement) {
        assertThatThrownBy(statement)
                .isInstanceOf(SQLException.class)
                .hasMessageContaining(constraintOrColumn)
                .extracting(thrown -> ((SQLException) thrown).getSQLState())
                .isEqualTo(sqlState);
    }

    @Override
    public void close() throws SQLException {
        try {
            connection.rollback();
        } finally {
            connection.close();
        }
    }

    private static void bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int i = 0; i < parameters.length; i++) {
            Object value = parameters[i];
            if (value == null) {
                statement.setNull(i + 1, Types.OTHER);
            } else if (value instanceof Instant instant) {
                statement.setTimestamp(i + 1, Timestamp.from(instant));
            } else {
                statement.setObject(i + 1, value);
            }
        }
    }
}
