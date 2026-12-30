package app.beverageinventory.repository;

import app.beverageinventory.domain.PushItem;
import app.beverageinventory.domain.RestaurantSettings;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.transaction.Transactional;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import javax.sql.DataSource;

/** The settings of the restaurant (V8), one record written by POST /sync/push (#133), over plain JDBC. */
@ApplicationScoped
public class SettingsRepository {

    private static final String UPDATED_AT = "SELECT updated_at FROM restaurant_settings WHERE id = ?";

    // LANDMINE: the WHERE of the update is the last-write-wins guard of
    // concurrent pushes (see CatalogRepository.UPSERT_SUPPLIER).
    private static final String UPSERT = "INSERT INTO restaurant_settings (id, order_header, updated_at)"
            + " VALUES (?, ?, ?) ON CONFLICT (id) DO UPDATE SET order_header = EXCLUDED.order_header,"
            + " updated_at = EXCLUDED.updated_at WHERE restaurant_settings.updated_at < EXCLUDED.updated_at";

    private final DataSource dataSource;

    SettingsRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** When the stored settings were changed; empty until the manager saves them once. */
    public Optional<Instant> updatedAt() {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement select = connection.prepareStatement(UPDATED_AT)) {
            select.setObject(1, RestaurantSettings.ID);
            try (ResultSet row = select.executeQuery()) {
                return row.next() ? Optional.of(row.getTimestamp(1).toInstant()) : Optional.empty();
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Could not read the version of the settings", e);
        }
    }

    /**
     * Stores the settings if there are none or the stored ones are older.
     *
     * @return false, and nothing changed, when the stored version is not older
     */
    @Transactional
    public boolean upsert(PushItem.Settings settings) {
        try (Connection connection = dataSource.getConnection();
                PreparedStatement upsert = connection.prepareStatement(UPSERT)) {
            upsert.setObject(1, RestaurantSettings.ID);
            upsert.setString(2, settings.orderHeader());
            upsert.setTimestamp(3, Timestamp.from(settings.updatedAt()));
            return upsert.executeUpdate() > 0;
        } catch (SQLException e) {
            throw new IllegalStateException("Could not store the settings", e);
        }
    }
}
