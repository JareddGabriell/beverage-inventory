package app.beverageinventory.domain;

import java.util.UUID;

/**
 * The settings of the restaurant (#133): one record, synced to every phone,
 * which only the manager changes.
 */
public final class RestaurantSettings {

    /**
     * The id of the one record.
     *
     * <p>LANDMINE: the app has the same constant (RestaurantSettingsEntity.kt), and V8
     * a check on it. Every other id is generated on the client; here two
     * phones of the manager would then create two records. Never change it.
     */
    public static final UUID ID = UUID.fromString("3f0d5d1c-6c1e-4b7a-9a52-7a1f0c9e2b64");

    private RestaurantSettings() {
    }
}
