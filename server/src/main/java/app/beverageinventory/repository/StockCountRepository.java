package app.beverageinventory.repository;

import app.beverageinventory.domain.PushItem;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Counts (V1) and their edits (V8) received by POST /sync/push (#57), over plain JDBC. Counts are
 * append-only (offline-sync.md): a count is inserted once and never updated,
 * and a correction is a row of its own.
 */
@ApplicationScoped
public class StockCountRepository {

    private static final String COUNT_EXISTS = "SELECT EXISTS (SELECT 1 FROM stock_count WHERE id = ?)";

    private static final String USER_EXISTS = "SELECT EXISTS (SELECT 1 FROM app_user WHERE id = ?)";

    private static final String IS_MANAGER =
            "SELECT EXISTS (SELECT 1 FROM app_user WHERE id = ? AND role = 'manager')";

    private static final String AUTHOR = "SELECT author_id FROM stock_count WHERE id = ?";

    private static final String EDIT_EXISTS = "SELECT EXISTS (SELECT 1 FROM stock_count_edit WHERE id = ?)";

    // Two pushes of one edit store it once, as for a count (see below).
    private static final String INSERT_EDIT = "INSERT INTO stock_count_edit (id, stock_count_id, product_id,"
            + " author_id, sender_id, old_quantity, new_quantity, edited_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)"
            + " ON CONFLICT (id) DO NOTHING";

    // Lines of the count itself do not count: a push of the same count at the
    // same time may have stored them since the service found no count, and the
    // insert reports that as a duplicate.
    private static final String LINE_IDS_IN_USE = "SELECT EXISTS (SELECT 1 FROM stock_count_item"
            + " WHERE id = ANY (?) AND stock_count_id <> ?)";

    // LANDMINE: ON CONFLICT DO NOTHING is what makes two pushes of one count
    // store it once. The second INSERT waits for the first transaction, then
    // meets the primary key and inserts nothing, without an error that would
    // abort its transaction; the service reports a duplicate.
    private static final String INSERT_COUNT = "INSERT INTO stock_count (id, author_id, sender_id,"
            + " started_at, counted_at) VALUES (?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";

    private static final String INSERT_LINE = "INSERT INTO stock_count_item (id, stock_count_id, product_id,"
            + " quantity, note) VALUES (?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";

    private final DataSource dataSource;

    StockCountRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public boolean countExists(UUID id) {
        return exists(COUNT_EXISTS, id, "check whether a count exists");
    }

    /** Whether a user has this id, active or not: an inactive user's queued counts still count. */
    public boolean userExists(UUID id) {
        return exists(USER_EXISTS, id, "check whether a user exists");
    }

    public boolean isManager(UUID id) {
        return exists(IS_MANAGER, id, "check whether a user is the manager");
    }

    /** Who made the count; empty when no count has the id. */
    public Optional<UUID> authorOf(UUID countId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(AUTHOR)) {
            select.setObject(1, countId);
            try (ResultSet row = select.executeQuery()) {
                return row.next() ? Optional.of(row.getObject(1, UUID.class)) : Optional.empty();
            }
        } catch (SQLException e) {
            throw failure("read the author of a count", e);
        }
    }

    public boolean editExists(UUID id) {
        return exists(EDIT_EXISTS, id, "check whether an edit exists");
    }

    /**
     * Inserts the edit, with the user who sent it.
     *
     * @return false, and nothing changed, when an edit with this id exists
     */
    @Transactional
    public boolean insertEdit(PushItem.CountEdit edit, UUID senderId) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement insert = connection.prepareStatement(INSERT_EDIT)) {
            insert.setObject(1, edit.id());
            insert.setObject(2, edit.countId());
            insert.setObject(3, edit.productId());
            insert.setObject(4, edit.authorId());
            insert.setObject(5, senderId);
            insert.setObject(6, edit.oldQuantity(), Types.INTEGER);
            insert.setInt(7, edit.newQuantity());
            insert.setTimestamp(8, Timestamp.from(edit.editedAt()));
            return insert.executeUpdate() > 0;
        } catch (SQLException e) {
            throw failure("store an edit of a count", e);
        }
    }

    /** Whether a line id belongs to a line of another count. */
    public boolean anyLineIdInUse(UUID countId, Collection<UUID> lineIds) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(LINE_IDS_IN_USE)) {
            select.setArray(1, connection.createArrayOf("uuid", lineIds.toArray()));
            select.setObject(2, countId);
            try (ResultSet row = select.executeQuery()) {
                return row.next() && row.getBoolean(1);
            }
        } catch (SQLException e) {
            throw failure("check the line ids of a count", e);
        }
    }

    /**
     * Inserts the count and its lines in one transaction, with the user who sent it.
     *
     * @return false, and nothing changed, when a count with this id exists
     * @throws LineIdInUseException when the id of a line belongs to another
     *                              count; the transaction is rolled back
     */
    @Transactional
    public boolean insert(PushItem.Count count, UUID senderId) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert = connection.prepareStatement(INSERT_COUNT)) {
                insert.setObject(1, count.id());
                insert.setObject(2, count.authorId());
                insert.setObject(3, senderId);
                insert.setTimestamp(4, count.startedAt() == null ? null : Timestamp.from(count.startedAt()));
                insert.setTimestamp(5, Timestamp.from(count.countedAt()));
                if (insert.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement insert = connection.prepareStatement(INSERT_LINE)) {
                for (PushItem.Line line : count.lines()) {
                    insert.setObject(1, line.id());
                    insert.setObject(2, count.id());
                    insert.setObject(3, line.productId());
                    insert.setInt(4, line.quantity());
                    insert.setString(5, line.note());
                    if (insert.executeUpdate() == 0) {
                        throw new LineIdInUseException();
                    }
                }
            }
            return true;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not store a count", e);
        }
    }

    private boolean exists(String sql, UUID id, String action) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(sql)) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                return row.next() && row.getBoolean(1);
            }
        } catch (SQLException e) {
            throw failure(action, e);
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
