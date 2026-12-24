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
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;

/** Suppliers and products (V1) written by POST /sync/push (#57), over plain JDBC. */
@ApplicationScoped
public class CatalogRepository {

    private static final String SUPPLIER_VERSION = "SELECT updated_at, deleted_at FROM supplier WHERE id = ?";

    private static final String PRODUCT_VERSION = "SELECT updated_at, deleted_at FROM product WHERE id = ?";

    private static final String PRODUCT_SUPPLIERS = "SELECT id, supplier_id FROM product WHERE id = ANY (?)";

    // LANDMINE: the WHERE of the update is the last-write-wins guard of
    // concurrent pushes. The second of two pushes of one version waits for
    // the first, then finds an updated_at that is not older and changes
    // nothing, and the service reads the row again to report a duplicate or
    // a stale item. Without it, a stale version could overwrite a newer one.
    private static final String UPSERT_SUPPLIER = "INSERT INTO supplier (id, name, whatsapp, notes, updated_at,"
            + " deleted_at) VALUES (?, ?, ?, ?, ?, ?)"
            + " ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, whatsapp = EXCLUDED.whatsapp,"
            + " notes = EXCLUDED.notes, updated_at = EXCLUDED.updated_at, deleted_at = EXCLUDED.deleted_at"
            + " WHERE supplier.updated_at < EXCLUDED.updated_at";

    private static final String UPSERT_PRODUCT = "INSERT INTO product (id, supplier_id, name, description,"
            + " units_per_package, min_stock, target_stock, updated_at, deleted_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)"
            + " ON CONFLICT (id) DO UPDATE SET supplier_id = EXCLUDED.supplier_id, name = EXCLUDED.name,"
            + " description = EXCLUDED.description, units_per_package = EXCLUDED.units_per_package,"
            + " min_stock = EXCLUDED.min_stock, target_stock = EXCLUDED.target_stock,"
            + " updated_at = EXCLUDED.updated_at, deleted_at = EXCLUDED.deleted_at"
            + " WHERE product.updated_at < EXCLUDED.updated_at";

    // A deleted supplier takes its products with it. Their updated_at moves
    // up to the supplier's, so an older edit of a product, still queued on a
    // phone, is stale and cannot bring it back.
    private static final String DELETE_PRODUCTS_OF_SUPPLIER = "UPDATE product SET deleted_at = ?,"
            + " updated_at = GREATEST(updated_at, ?) WHERE supplier_id = ? AND deleted_at IS NULL";

    private final DataSource dataSource;

    CatalogRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public Optional<StoredVersion> supplierVersion(UUID id) {
        return version(SUPPLIER_VERSION, id, "read the version of a supplier");
    }

    public Optional<StoredVersion> productVersion(UUID id) {
        return version(PRODUCT_VERSION, id, "read the version of a product");
    }

    /** The supplier of each product that exists among the ids, deleted or not. */
    public Map<UUID, UUID> suppliersOfProducts(Collection<UUID> productIds) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(PRODUCT_SUPPLIERS)) {
            select.setArray(1, connection.createArrayOf("uuid", productIds.toArray()));
            Map<UUID, UUID> suppliers = new HashMap<>();
            try (ResultSet row = select.executeQuery()) {
                while (row.next()) {
                    suppliers.put(row.getObject(1, UUID.class), row.getObject(2, UUID.class));
                }
            }
            return suppliers;
        } catch (SQLException e) {
            throw failure("read the suppliers of products", e);
        }
    }

    /**
     * Stores the supplier if it is new or older than this version, and soft
     * deletes its products when this version deletes it, in one transaction.
     *
     * @return false, and nothing changed, when the stored version is not older
     */
    @Transactional
    public boolean upsertSupplier(PushItem.Supplier supplier) {
        try (Connection connection = dataSource.getConnection()) {
            try (PreparedStatement upsert = connection.prepareStatement(UPSERT_SUPPLIER)) {
                upsert.setObject(1, supplier.id());
                upsert.setString(2, supplier.name());
                upsert.setString(3, supplier.whatsapp());
                upsert.setString(4, supplier.notes());
                upsert.setTimestamp(5, Timestamp.from(supplier.updatedAt()));
                setInstant(upsert, 6, supplier.deletedAt());
                if (upsert.executeUpdate() == 0) {
                    return false;
                }
            }
            if (supplier.deletedAt() != null) {
                try (PreparedStatement cascade = connection.prepareStatement(DELETE_PRODUCTS_OF_SUPPLIER)) {
                    cascade.setTimestamp(1, Timestamp.from(supplier.deletedAt()));
                    cascade.setTimestamp(2, Timestamp.from(supplier.updatedAt()));
                    cascade.setObject(3, supplier.id());
                    cascade.executeUpdate();
                }
            }
            return true;
        } catch (SQLException e) {
            throw failure("store a supplier", e);
        }
    }

    /**
     * Stores the product if it is new or older than this version.
     *
     * @return false, and nothing changed, when the stored version is not older
     */
    @Transactional
    public boolean upsertProduct(PushItem.Product product) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement upsert = connection.prepareStatement(UPSERT_PRODUCT)) {
            upsert.setObject(1, product.id());
            upsert.setObject(2, product.supplierId());
            upsert.setString(3, product.name());
            upsert.setString(4, product.description());
            upsert.setInt(5, product.unitsPerPackage());
            setInteger(upsert, 6, product.minStock());
            setInteger(upsert, 7, product.targetStock());
            upsert.setTimestamp(8, Timestamp.from(product.updatedAt()));
            setInstant(upsert, 9, product.deletedAt());
            return upsert.executeUpdate() > 0;
        } catch (SQLException e) {
            throw failure("store a product", e);
        }
    }

    private Optional<StoredVersion> version(String sql, UUID id, String action) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(sql)) {
            select.setObject(1, id);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    return Optional.empty();
                }
                Timestamp deletedAt = row.getTimestamp("deleted_at");
                return Optional.of(new StoredVersion(row.getTimestamp("updated_at").toInstant(),
                        deletedAt == null ? null : deletedAt.toInstant()));
            }
        } catch (SQLException e) {
            throw failure(action, e);
        }
    }

    private static void setInstant(PreparedStatement statement, int index, Instant value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.TIMESTAMP_WITH_TIMEZONE);
        } else {
            statement.setTimestamp(index, Timestamp.from(value));
        }
    }

    private static void setInteger(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setInt(index, value);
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
