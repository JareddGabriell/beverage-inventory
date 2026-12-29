package app.beverageinventory.repository;

import app.beverageinventory.domain.PackageType;
import app.beverageinventory.domain.PullCursor;
import app.beverageinventory.domain.PulledChange;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * The changes read by GET /sync/pull (#58), over plain JDBC: users,
 * suppliers, products and counts, in (change_xid, change_seq) order, deleted
 * rows included (offline-sync.md). V5 explains the order and the horizon.
 */
@ApplicationScoped
public class SyncPullRepository {

    // One snapshot for the whole page: the horizon, the positions and the rows
    // agree. It must be the first statement of the transaction.
    private static final String SNAPSHOT = "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY";

    // LANDMINE: the horizon is what keeps a late commit from being skipped.
    // Every transaction below it has finished, so every change below it is
    // already visible; a change at or above it may still have neighbours in
    // flight, and waits for a later pull.
    private static final String HORIZON = "SELECT pg_snapshot_xmin(pg_current_snapshot())::text";

    private static final String POSITIONS = "SELECT kind, id, change_xid::text, change_seq FROM ("
            + " SELECT 'USER' AS kind, id, change_xid, change_seq FROM app_user"
            + " UNION ALL SELECT 'SUPPLIER', id, change_xid, change_seq FROM supplier"
            + " UNION ALL SELECT 'PRODUCT', id, change_xid, change_seq FROM product"
            + " UNION ALL SELECT 'COUNT', id, change_xid, change_seq FROM stock_count"
            + ") AS change"
            + " WHERE change_xid < CAST(? AS xid8) AND (change_xid, change_seq) > (CAST(? AS xid8), ?)"
            + " ORDER BY change_xid, change_seq LIMIT ?";

    private static final String USERS = "SELECT id, username, active FROM app_user WHERE id = ANY (?)";

    private static final String SUPPLIERS = "SELECT id, name, whatsapp, notes, updated_at, deleted_at"
            + " FROM supplier WHERE id = ANY (?)";

    private static final String PRODUCTS = "SELECT id, supplier_id, name, description, package_type,"
            + " units_per_package, min_stock, target_stock, updated_at, deleted_at FROM product WHERE id = ANY (?)";

    private static final String COUNTS = "SELECT id, author_id, counted_at FROM stock_count"
            + " WHERE id = ANY (?)";

    private static final String LINES = "SELECT stock_count_id, id, product_id, quantity, note"
            + " FROM stock_count_item WHERE stock_count_id = ANY (?) ORDER BY change_seq";

    private final DataSource dataSource;

    SyncPullRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * The first changes after the position, in change order, of transactions
     * that finished before this read began.
     *
     * @param after the position of the last change the device has
     * @param max   the most changes to return
     */
    @Transactional
    public List<PulledChange> changesAfter(PullCursor after, int max) {
        try (Connection connection = dataSource.getConnection()) {
            try (Statement snapshot = connection.createStatement()) {
                snapshot.execute(SNAPSHOT);
            }
            List<Position> positions = positions(connection, horizon(connection), after, max);
            // By kind: a client chooses its ids, and two kinds may share one.
            Map<Key, PulledChange> rows = new HashMap<>();
            users(connection, of(positions, "USER"), rows);
            suppliers(connection, of(positions, "SUPPLIER"), rows);
            products(connection, of(positions, "PRODUCT"), rows);
            counts(connection, of(positions, "COUNT"), rows);
            return positions.stream()
                    .map(position -> Objects.requireNonNull(rows.get(new Key(position.kind(), position.id()))))
                    .toList();
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read the changes of a pull", e);
        }
    }

    private static String horizon(Connection connection) throws SQLException {
        try (Statement select = connection.createStatement(); ResultSet row = select.executeQuery(HORIZON)) {
            if (!row.next()) {
                throw new IllegalStateException("The horizon query returned no row");
            }
            return row.getString(1);
        }
    }

    private static List<Position> positions(Connection connection, String horizon, PullCursor after, int max)
            throws SQLException {
        try (PreparedStatement select = connection.prepareStatement(POSITIONS)) {
            select.setString(1, horizon);
            select.setString(2, Long.toString(after.transaction()));
            select.setLong(3, after.sequence());
            select.setInt(4, max);
            List<Position> positions = new ArrayList<>();
            try (ResultSet row = select.executeQuery()) {
                while (row.next()) {
                    positions.add(new Position(row.getString(1), row.getObject(2, UUID.class),
                            new PullCursor(Long.parseLong(row.getString(3)), row.getLong(4))));
                }
            }
            return positions;
        }
    }

    private static void users(Connection connection, Map<UUID, PullCursor> positions, Map<Key, PulledChange> rows)
            throws SQLException {
        try (PreparedStatement select = byIds(connection, USERS, positions.keySet()); ResultSet row = select.executeQuery()) {
            while (row.next()) {
                UUID id = row.getObject("id", UUID.class);
                rows.put(new Key("USER", id), new PulledChange.User(positions.get(id), id, row.getString("username"),
                        row.getBoolean("active")));
            }
        }
    }

    private static void suppliers(Connection connection, Map<UUID, PullCursor> positions, Map<Key, PulledChange> rows)
            throws SQLException {
        try (PreparedStatement select = byIds(connection, SUPPLIERS, positions.keySet()); ResultSet row = select.executeQuery()) {
            while (row.next()) {
                UUID id = row.getObject("id", UUID.class);
                rows.put(new Key("SUPPLIER", id), new PulledChange.Supplier(positions.get(id), id, row.getString("name"),
                        row.getString("whatsapp"), row.getString("notes"), instant(row, "updated_at"),
                        instant(row, "deleted_at")));
            }
        }
    }

    private static void products(Connection connection, Map<UUID, PullCursor> positions, Map<Key, PulledChange> rows)
            throws SQLException {
        try (PreparedStatement select = byIds(connection, PRODUCTS, positions.keySet()); ResultSet row = select.executeQuery()) {
            while (row.next()) {
                UUID id = row.getObject("id", UUID.class);
                rows.put(new Key("PRODUCT", id), new PulledChange.Product(positions.get(id), id, row.getObject("supplier_id", UUID.class),
                        row.getString("name"), row.getString("description"),
                        PackageType.valueOf(row.getString("package_type")), row.getInt("units_per_package"),
                        row.getObject("min_stock", Integer.class), row.getObject("target_stock", Integer.class),
                        instant(row, "updated_at"), instant(row, "deleted_at")));
            }
        }
    }

    private static void counts(Connection connection, Map<UUID, PullCursor> positions, Map<Key, PulledChange> rows)
            throws SQLException {
        Map<UUID, List<PulledChange.Line>> lines = lines(connection, positions.keySet());
        try (PreparedStatement select = byIds(connection, COUNTS, positions.keySet()); ResultSet row = select.executeQuery()) {
            while (row.next()) {
                UUID id = row.getObject("id", UUID.class);
                rows.put(new Key("COUNT", id), new PulledChange.Count(positions.get(id), id,
                        row.getObject("author_id", UUID.class), instant(row, "counted_at"),
                        lines.getOrDefault(id, List.of())));
            }
        }
    }

    private static Map<UUID, List<PulledChange.Line>> lines(Connection connection, Collection<UUID> countIds)
            throws SQLException {
        Map<UUID, List<PulledChange.Line>> lines = new HashMap<>();
        try (PreparedStatement select = byIds(connection, LINES, countIds); ResultSet row = select.executeQuery()) {
            while (row.next()) {
                lines.computeIfAbsent(row.getObject("stock_count_id", UUID.class), id -> new ArrayList<>())
                        .add(new PulledChange.Line(row.getObject("id", UUID.class),
                                row.getObject("product_id", UUID.class), row.getInt("quantity"),
                                row.getString("note")));
            }
        }
        return lines;
    }

    private static PreparedStatement byIds(Connection connection, String sql, Collection<UUID> ids)
            throws SQLException {
        PreparedStatement select = connection.prepareStatement(sql);
        try {
            select.setArray(1, connection.createArrayOf("uuid", ids.toArray()));
            return select;
        } catch (SQLException e) {
            select.close();
            throw e;
        }
    }

    /** The positions of one kind of change, by id. */
    private static Map<UUID, PullCursor> of(List<Position> positions, String kind) {
        Map<UUID, PullCursor> byId = new HashMap<>();
        positions.stream().filter(position -> position.kind().equals(kind))
                .forEach(position -> byId.put(position.id(), position.position()));
        return byId;
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        Timestamp value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /** Where one change stands in the order, before its row is read. */
    private record Position(String kind, UUID id, PullCursor position) {
    }

    private record Key(String kind, UUID id) {
    }
}
