package app.beverageinventory.api.sync;

import app.beverageinventory.domain.RestaurantSettings;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * The ids a sync test sends, the rows the server stored under them, and their
 * deletion after the test. The server commits each item in its own
 * transaction, so the tests read committed rows and must delete them: counts
 * reference users, and the users of a test are deleted after it. Close this
 * before the TestUsers of the test.
 */
final class SyncRows implements AutoCloseable {

    private final DataSource dataSource;
    private final List<UUID> suppliers = new ArrayList<>();
    private final List<UUID> products = new ArrayList<>();
    private final List<UUID> counts = new ArrayList<>();

    SyncRows(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    UUID newSupplier() {
        return track(suppliers);
    }

    UUID newProduct() {
        return track(products);
    }

    UUID newCount() {
        return track(counts);
    }

    /** The columns of a supplier, product or count row by name, or an empty map when there is no row. */
    Map<String, Object> row(String table, UUID id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement("SELECT * FROM " + table + " WHERE id = ?")) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                Map<String, Object> columns = new LinkedHashMap<>();
                if (row.next()) {
                    for (int i = 1; i <= row.getMetaData().getColumnCount(); i++) {
                        Object value = row.getObject(i);
                        columns.put(row.getMetaData().getColumnName(i),
                                value instanceof Timestamp time ? time.toInstant() : value);
                    }
                }
                return columns;
            }
        }
    }

    Instant instant(String table, UUID id, String column) throws SQLException {
        return (Instant) row(table, id).get(column);
    }

    /** The lines of a count as product id to quantity. */
    Map<UUID, Integer> lines(UUID countId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(
                        "SELECT product_id, quantity FROM stock_count_item WHERE stock_count_id = ?")) {
            select.setObject(1, countId);
            try (ResultSet row = select.executeQuery()) {
                Map<UUID, Integer> lines = new LinkedHashMap<>();
                while (row.next()) {
                    lines.put(row.getObject(1, UUID.class), row.getInt(2));
                }
                return lines;
            }
        }
    }

    /** The lines of an order, each as product|packages|type|units per package, by product. */
    List<String> orderLines(UUID orderId) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement("SELECT product_id, packages, package_type,"
                        + " units_per_package FROM supplier_order_item WHERE supplier_order_id = ? ORDER BY product_id")) {
            select.setObject(1, orderId);
            try (ResultSet row = select.executeQuery()) {
                List<String> lines = new ArrayList<>();
                while (row.next()) {
                    lines.add(row.getString(1) + "|" + row.getInt(2) + "|" + row.getString(3) + "|" + row.getInt(4));
                }
                return lines;
            }
        }
    }

    long rowsWithId(String table, UUID id) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(
                        "SELECT count(*) FROM " + table + " WHERE id = ?")) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                return row.next() ? row.getLong(1) : 0;
            }
        }
    }

    /** Fills the columns that nothing writes any more (#123), as a server from before it did. */
    void storeStockLevels(UUID productId, int minStock, int targetStock) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement update = connection.prepareStatement(
                        "UPDATE product SET min_stock = ?, target_stock = ? WHERE id = ?")) {
            update.setInt(1, minStock);
            update.setInt(2, targetStock);
            update.setObject(3, productId);
            update.executeUpdate();
        }
    }

    @Override
    public void close() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            deleteAll(connection, "DELETE FROM supplier_order_item WHERE supplier_order_id IN"
                    + " (SELECT id FROM supplier_order WHERE stock_count_id = ? OR supplier_id = ?)", counts, suppliers);
            deleteAll(connection, "DELETE FROM supplier_order WHERE stock_count_id = ? OR supplier_id = ?",
                    counts, suppliers);
            deleteAll(connection, "DELETE FROM stock_count_edit WHERE stock_count_id = ? OR product_id = ?",
                    counts, products);
            deleteAll(connection, "DELETE FROM restaurant_settings WHERE id = ? OR id = ?",
                    List.of(RestaurantSettings.ID), List.of());
            deleteAll(connection, "DELETE FROM stock_count_item WHERE stock_count_id = ? OR product_id = ?",
                    counts, products);
            deleteAll(connection, "DELETE FROM stock_count WHERE id = ? OR supplier_id = ?", counts, suppliers);
            deleteAll(connection, "DELETE FROM product WHERE id = ? OR supplier_id = ?", products, suppliers);
            deleteAll(connection, "DELETE FROM supplier WHERE id = ? OR id = ?", suppliers, suppliers);
        }
    }

    private static void deleteAll(Connection connection, String sql, List<UUID> first, List<UUID> second)
            throws SQLException {
        List<UUID> ids = new ArrayList<>(first);
        ids.addAll(second);
        try (PreparedStatement delete = connection.prepareStatement(sql)) {
            for (UUID id : ids) {
                delete.setObject(1, id);
                delete.setObject(2, id);
                delete.executeUpdate();
            }
        }
    }

    private static UUID track(List<UUID> ids) {
        UUID id = UUID.randomUUID();
        ids.add(id);
        return id;
    }
}
