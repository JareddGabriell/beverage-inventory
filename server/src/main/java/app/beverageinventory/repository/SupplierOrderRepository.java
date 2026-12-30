package app.beverageinventory.repository;

import app.beverageinventory.domain.OrderLine;
import app.beverageinventory.domain.PushItem;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.UUID;
import javax.sql.DataSource;

/**
 * Orders (V8) received by POST /sync/push (#133), over plain JDBC.
 * Append-only, like the counts: an order that changed is another order.
 */
@ApplicationScoped
public class SupplierOrderRepository {

    private static final String ORDER_EXISTS = "SELECT EXISTS (SELECT 1 FROM supplier_order WHERE id = ?)";

    // LANDMINE: ON CONFLICT DO NOTHING is what makes two pushes of one order
    // store it once (see StockCountRepository.INSERT_COUNT).
    private static final String INSERT_ORDER = "INSERT INTO supplier_order (id, stock_count_id, supplier_id,"
            + " author_id, sender_id, ordered_at, message) VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";

    private static final String INSERT_LINE = "INSERT INTO supplier_order_item (supplier_order_id, product_id,"
            + " packages, package_type, units_per_package) VALUES (?, ?, ?, ?, ?)";

    private final DataSource dataSource;

    SupplierOrderRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public boolean orderExists(UUID id) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(ORDER_EXISTS)) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                return row.next() && row.getBoolean(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not check whether an order exists", e);
        }
    }

    /**
     * Inserts the order and its lines in one transaction, with the user who sent it.
     *
     * @return false, and nothing changed, when an order with this id exists
     */
    @Transactional
    public boolean insert(PushItem.Order order, UUID senderId) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement insert = connection.prepareStatement(INSERT_ORDER)) {
                insert.setObject(1, order.id());
                insert.setObject(2, order.countId());
                insert.setObject(3, order.supplierId());
                insert.setObject(4, order.authorId());
                insert.setObject(5, senderId);
                insert.setTimestamp(6, Timestamp.from(order.orderedAt()));
                insert.setString(7, order.message());
                if (insert.executeUpdate() == 0) {
                    return false;
                }
            }
            try (PreparedStatement insert = connection.prepareStatement(INSERT_LINE)) {
                for (OrderLine line : order.lines()) {
                    insert.setObject(1, order.id());
                    insert.setObject(2, line.productId());
                    insert.setInt(3, line.packages());
                    insert.setString(4, line.packageType().name());
                    insert.setInt(5, line.unitsPerPackage());
                    insert.executeUpdate();
                }
            }
            return true;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not store an order", e);
        }
    }
}
