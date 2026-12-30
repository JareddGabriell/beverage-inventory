package app.beverageinventory.api.sync;

import app.beverageinventory.domain.OrderLine;
import app.beverageinventory.domain.PackageType;
import app.beverageinventory.domain.PushItem;
import app.beverageinventory.domain.RestaurantSettings;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Reads the payload of each pushed item, the JSON of the app's outbox
 * (android/.../OutboxPayloads.kt): ids as canonical UUID strings, times as
 * ISO-8601 instants. An item whose type is unknown, or whose payload lacks a
 * required field or has a value of the wrong kind, becomes
 * {@link PushItem.Malformed}, and only that item is refused.
 */
@ApplicationScoped
class PushItemReader {

    private final ObjectMapper mapper;

    PushItemReader(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    List<PushItem> read(List<PushItemRequest> requests) {
        List<PushItem> items = new ArrayList<>(requests.size());
        for (PushItemRequest request : requests) {
            items.add(read(request));
        }
        return items;
    }

    private PushItem read(PushItemRequest request) {
        if (request == null) {
            return new PushItem.Malformed(null, null);
        }
        try {
            return switch (request.type() == null ? "" : request.type()) {
                case "SUPPLIER" -> supplier(payload(request, SupplierPayload.class));
                case "PRODUCT" -> product(payload(request, ProductPayload.class));
                case "SETTINGS" -> settings(payload(request, SettingsPayload.class));
                case "COUNT" -> count(payload(request, CountPayload.class));
                case "COUNT_EDIT" -> countEdit(payload(request, CountEditPayload.class));
                case "ORDER" -> order(payload(request, OrderPayload.class));
                default -> malformed(request);
            };
        } catch (MalformedException | JacksonException e) {
            return malformed(request);
        }
    }

    private <T> T payload(PushItemRequest request, Class<T> type) {
        if (request.payload() == null || !request.payload().isObject()) {
            throw new MalformedException();
        }
        return mapper.treeToValue(request.payload(), type);
    }

    private static PushItem.Supplier supplier(SupplierPayload payload) {
        return new PushItem.Supplier(uuid(payload.id()), payload.name(), payload.whatsapp(), payload.notes(),
                instant(payload.updatedAt()), optionalInstant(payload.deletedAt()));
    }

    private static PushItem.Product product(ProductPayload payload) {
        int units = required(payload.unitsPerPackage());
        return new PushItem.Product(uuid(payload.id()), uuid(payload.supplierId()), payload.name(),
                payload.description(), packageType(payload.packageType(), units), units,
                instant(payload.updatedAt()), optionalInstant(payload.deletedAt()));
    }

    private static PushItem.Count count(CountPayload payload) {
        List<PushItem.Line> lines = new ArrayList<>();
        for (CountItemPayload line : required(payload.items())) {
            if (line == null) {
                throw new MalformedException();
            }
            lines.add(new PushItem.Line(uuid(line.id()), uuid(line.productId()), required(line.quantity()),
                    line.note()));
        }
        return new PushItem.Count(uuid(payload.id()), uuid(payload.authorId()), optionalInstant(payload.startedAt()),
                instant(payload.countedAt()), lines);
    }

    private static PushItem.CountEdit countEdit(CountEditPayload payload) {
        return new PushItem.CountEdit(uuid(payload.id()), uuid(payload.countId()), uuid(payload.productId()),
                uuid(payload.authorId()), payload.oldQuantity(), required(payload.newQuantity()),
                instant(payload.editedAt()));
    }

    private static PushItem.Order order(OrderPayload payload) {
        List<OrderLine> lines = new ArrayList<>();
        for (OrderItemPayload line : required(payload.items())) {
            if (line == null) {
                throw new MalformedException();
            }
            lines.add(new OrderLine(uuid(line.productId()), required(line.packages()),
                    knownPackageType(required(line.packageType())), required(line.unitsPerPackage())));
        }
        return new PushItem.Order(uuid(payload.id()), uuid(payload.countId()), uuid(payload.supplierId()),
                uuid(payload.authorId()), instant(payload.orderedAt()), payload.message(), lines);
    }

    /** One record only (RestaurantSettings): another id is not the settings. */
    private static PushItem.Settings settings(SettingsPayload payload) {
        if (!uuid(payload.id()).equals(RestaurantSettings.ID)) {
            throw new MalformedException();
        }
        return new PushItem.Settings(payload.orderHeader(), instant(payload.updatedAt()));
    }

    /** The id in the payload, when it is a string, so the result can name the refused item. */
    private static PushItem.Malformed malformed(PushItemRequest request) {
        JsonNode id = request.payload() == null ? null : request.payload().get("id");
        return new PushItem.Malformed(request.type(), id != null && id.isString() ? id.stringValue() : null);
    }

    /** A canonical UUID only: UUID.fromString also accepts short forms such as 1-1-1-1-1. */
    private static UUID uuid(String text) {
        try {
            UUID id = UUID.fromString(required(text));
            if (!id.toString().equals(text.toLowerCase(Locale.ROOT))) {
                throw new MalformedException();
            }
            return id;
        } catch (IllegalArgumentException e) {
            throw new MalformedException(e);
        }
    }

    /** Without a type, an edit that the app queued before the types (#118): it goes by its units. */
    private static PackageType packageType(String text, int unitsPerPackage) {
        return text == null ? PackageType.defaultFor(unitsPerPackage) : knownPackageType(text);
    }

    private static PackageType knownPackageType(String text) {
        try {
            return PackageType.valueOf(text);
        } catch (IllegalArgumentException e) {
            throw new MalformedException(e);
        }
    }

    private static Instant instant(String text) {
        try {
            return Instant.parse(required(text));
        } catch (DateTimeParseException e) {
            throw new MalformedException(e);
        }
    }

    private static Instant optionalInstant(String text) {
        return text == null ? null : instant(text);
    }

    private static <T> T required(T value) {
        if (value == null) {
            throw new MalformedException();
        }
        return value;
    }

    /** The JSON shapes of OutboxPayloads.kt. Texts stay strings until read, so a bad one refuses only its item. */
    record SupplierPayload(String id, String name, String whatsapp, String notes, String updatedAt,
            String deletedAt) {
    }

    /** A product queued before #123 also has a minStock and a targetStock, which are ignored. */
    record ProductPayload(String id, String supplierId, String name, String description, String packageType,
            Integer unitsPerPackage, String updatedAt, String deletedAt) {
    }

    /** A count queued before #118 also has a supplierId, which is ignored; one queued before #133 has no startedAt. */
    record CountPayload(String id, String authorId, String startedAt, String countedAt,
            List<CountItemPayload> items) {
    }

    record CountEditPayload(String id, String countId, String productId, String authorId, Integer oldQuantity,
            Integer newQuantity, String editedAt) {
    }

    record OrderPayload(String id, String countId, String supplierId, String authorId, String orderedAt,
            String message, List<OrderItemPayload> items) {
    }

    record OrderItemPayload(String productId, Integer packages, String packageType, Integer unitsPerPackage) {
    }

    record SettingsPayload(String id, String orderHeader, String updatedAt) {
    }

    record CountItemPayload(String id, String productId, Integer quantity, String note) {
    }

    /** One item cannot be read; caught in {@link #read(PushItemRequest)}, never thrown out of this class. */
    private static final class MalformedException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        MalformedException() {
            this(null);
        }

        MalformedException(Throwable cause) {
            super(null, cause, false, false);
        }
    }
}
