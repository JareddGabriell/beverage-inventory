package app.beverageinventory.api.sync;

import app.beverageinventory.domain.PulledChange;
import app.beverageinventory.service.sync.PullResult;
import java.time.Instant;
import java.util.List;

/**
 * A page of GET /sync/pull (#58). Each change has the type and the payload
 * shape of a push item (PushItemReader), so the app reads what it writes:
 * ids as canonical UUID strings and times as ISO-8601 instants. USER is the
 * one type the app never pushes.
 *
 * <p>LANDMINE: a change to these shapes that an installed app cannot read
 * needs a new payload version, while v2 keeps its shapes (offline-sync.md).
 * v1 ended with #118, before any build was released.
 *
 * @param cursor  opaque: the app stores it and sends it back unchanged
 * @param hasMore whether the app should pull again at once
 */
public record SyncPullResponse(String version, List<Change> changes, String cursor, boolean hasMore) {

    public SyncPullResponse {
        changes = List.copyOf(changes);
    }

    /** One change: USER, SUPPLIER, PRODUCT, SETTINGS, COUNT, COUNT_EDIT or ORDER, and the current version of the row. */
    public record Change(String type, Payload payload) {
    }

    /** The JSON of one row. */
    public sealed interface Payload {
    }

    /** A line of the user directory: never the email, role or password. */
    public record UserPayload(String id, String username, boolean active) implements Payload {
    }

    public record SupplierPayload(String id, String name, String whatsapp, String notes, String updatedAt,
            String deletedAt) implements Payload {
    }

    public record ProductPayload(String id, String supplierId, String name, String description, String packageType,
            int unitsPerPackage, String updatedAt, String deletedAt) implements Payload {
    }

    /** startedAt is null for a count from before the reports (#133). */
    public record CountPayload(String id, String authorId, String startedAt, String countedAt,
            List<CountItemPayload> items) implements Payload {

        public CountPayload {
            items = List.copyOf(items);
        }
    }

    public record CountItemPayload(String id, String productId, int quantity, String note) {
    }

    /** oldQuantity is null for a product that the count did not have. */
    public record CountEditPayload(String id, String countId, String productId, String authorId, Integer oldQuantity,
            int newQuantity, String editedAt) implements Payload {
    }

    public record OrderPayload(String id, String countId, String supplierId, String authorId, String orderedAt,
            String message, List<OrderItemPayload> items) implements Payload {

        public OrderPayload {
            items = List.copyOf(items);
        }
    }

    public record OrderItemPayload(String productId, int packages, String packageType, int unitsPerPackage) {
    }

    public record SettingsPayload(String id, String orderHeader, String updatedAt) implements Payload {
    }

    /** Leaves the changes out: they hold personal data (security.md). */
    @Override
    public String toString() {
        return "SyncPullResponse[version=" + version + ", changes=" + changes.size() + ", hasMore=" + hasMore + "]";
    }

    static SyncPullResponse of(String version, PullResult result) {
        return new SyncPullResponse(version, result.changes().stream().map(SyncPullResponse::change).toList(),
                result.cursor(), result.hasMore());
    }

    private static Change change(PulledChange change) {
        return switch (change) {
            case PulledChange.User user -> new Change("USER",
                    new UserPayload(user.id().toString(), user.username(), user.active()));
            case PulledChange.Supplier supplier -> new Change("SUPPLIER",
                    new SupplierPayload(supplier.id().toString(), supplier.name(), supplier.whatsapp(),
                            supplier.notes(), time(supplier.updatedAt()), time(supplier.deletedAt())));
            case PulledChange.Product product -> new Change("PRODUCT",
                    new ProductPayload(product.id().toString(), product.supplierId().toString(), product.name(),
                            product.description(), product.packageType().name(), product.unitsPerPackage(),
                            time(product.updatedAt()), time(product.deletedAt())));
            case PulledChange.Count count -> new Change("COUNT",
                    new CountPayload(count.id().toString(), count.authorId().toString(),
                            time(count.startedAt()), time(count.countedAt()),
                            count.lines().stream().map(line -> new CountItemPayload(line.id().toString(),
                                    line.productId().toString(), line.quantity(), line.note())).toList()));
            case PulledChange.CountEdit edit -> new Change("COUNT_EDIT",
                    new CountEditPayload(edit.id().toString(), edit.countId().toString(),
                            edit.productId().toString(), edit.authorId().toString(), edit.oldQuantity(),
                            edit.newQuantity(), time(edit.editedAt())));
            case PulledChange.Order order -> new Change("ORDER",
                    new OrderPayload(order.id().toString(), order.countId().toString(),
                            order.supplierId().toString(), order.authorId().toString(), time(order.orderedAt()),
                            order.message(),
                            order.lines().stream().map(line -> new OrderItemPayload(line.productId().toString(),
                                    line.packages(), line.packageType().name(), line.unitsPerPackage())).toList()));
            case PulledChange.Settings settings -> new Change("SETTINGS",
                    new SettingsPayload(settings.id().toString(), settings.orderHeader(),
                            time(settings.updatedAt())));
        };
    }

    private static String time(Instant instant) {
        return instant == null ? null : instant.toString();
    }
}
