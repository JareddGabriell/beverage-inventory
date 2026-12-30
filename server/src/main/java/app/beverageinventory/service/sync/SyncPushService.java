package app.beverageinventory.service.sync;

import app.beverageinventory.domain.CountEditRules;
import app.beverageinventory.domain.CountEditRules.Person;
import app.beverageinventory.domain.DeviceTimes;
import app.beverageinventory.domain.LastWriteWins;
import app.beverageinventory.domain.OrderLine;
import app.beverageinventory.domain.PushItem;
import app.beverageinventory.domain.PushReason;
import app.beverageinventory.domain.PushRules;
import app.beverageinventory.domain.PushStatus;
import app.beverageinventory.repository.CatalogRepository;
import app.beverageinventory.repository.LineIdInUseException;
import app.beverageinventory.repository.SettingsRepository;
import app.beverageinventory.repository.StockCountRepository;
import app.beverageinventory.repository.StoredVersion;
import app.beverageinventory.repository.SupplierOrderRepository;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jboss.logging.Logger;

/**
 * POST /sync/push (#57, offline-sync.md): applies a batch of a device's
 * changes, each item on its own, so a refused item never stops the rest.
 * Every handler is safe for at-least-once delivery: an item applied before
 * is a duplicate, and an older catalog version is stale.
 *
 * <p>The catalog and the settings are applied first, then the counts, the edits
 * of counts and the orders, so an item can refer to one created in the same
 * batch; the results keep the order of the items. Permissions come from the sender's token, never from the payload.
 */
@ApplicationScoped
public class SyncPushService {

    private static final Logger LOG = Logger.getLogger(SyncPushService.class);

    /** The turn of the orders, which refer to counts, suppliers and products (see turnOf). */
    private static final int LAST_TURN = 3;

    private final CatalogRepository catalog;
    private final StockCountRepository counts;
    private final SupplierOrderRepository orders;
    private final SettingsRepository settings;
    private final Clock clock;

    SyncPushService(CatalogRepository catalog, StockCountRepository counts, SupplierOrderRepository orders,
            SettingsRepository settings, Clock clock) {
        this.catalog = catalog;
        this.counts = counts;
        this.orders = orders;
        this.settings = settings;
        this.clock = clock;
    }

    /**
     * Applies the items and returns one result per item, in the order of the items.
     *
     * @param senderId the user of the access token, recorded as the sender of each count, edit and order
     * @param manager  whether the sender is the manager, who alone edits the catalog and the settings, and orders
     * @return one result per item, in the order of the items
     */
    public List<PushResult> push(UUID senderId, boolean manager, List<PushItem> items) {
        PushResult[] results = new PushResult[items.size()];
        for (int turn = 0; turn <= LAST_TURN; turn++) {
            for (int i = 0; i < items.size(); i++) {
                if (turnOf(items.get(i)) == turn) {
                    results[i] = apply(items.get(i), senderId, manager);
                }
            }
        }
        List<PushResult> all = List.of(results);
        log(senderId, all);
        return all;
    }

    /** When an item of a batch is applied: after everything it can refer to. */
    private static int turnOf(PushItem item) {
        return switch (item) {
            case PushItem.Malformed _, PushItem.Supplier _, PushItem.Product _, PushItem.Settings _ -> 0;
            case PushItem.Count _ -> 1;
            case PushItem.CountEdit _ -> 2;
            case PushItem.Order _ -> LAST_TURN;
        };
    }

    private PushResult apply(PushItem item, UUID senderId, boolean manager) {
        return switch (item) {
            case PushItem.Malformed malformed -> refused(malformed, PushStatus.INVALID, PushReason.MALFORMED_ITEM);
            case PushItem.Supplier supplier when !manager -> forbidden(supplier, PushReason.STAFF_CANNOT_EDIT_CATALOG);
            case PushItem.Product product when !manager -> forbidden(product, PushReason.STAFF_CANNOT_EDIT_CATALOG);
            case PushItem.Settings changed when !manager ->
                forbidden(changed, PushReason.STAFF_CANNOT_CHANGE_SETTINGS);
            case PushItem.Supplier supplier -> applySupplier(supplier);
            case PushItem.Product product -> applyProduct(product);
            case PushItem.Settings changed -> applySettings(changed);
            case PushItem.Count count -> applyCount(count, senderId);
            case PushItem.CountEdit edit -> applyCountEdit(edit, new Person(senderId, manager));
            // There is one manager, so an order that someone else made was made by staff.
            case PushItem.Order order when !manager || !order.authorId().equals(senderId) ->
                forbidden(order, PushReason.STAFF_CANNOT_ORDER);
            case PushItem.Order order -> applyOrder(order, senderId);
        };
    }

    private PushResult applySupplier(PushItem.Supplier supplier) {
        Optional<PushReason> problem = timeProblem(supplier.updatedAt(), supplier.deletedAt())
                .or(() -> PushRules.supplier(supplier.name(), supplier.whatsapp(), supplier.notes()));
        if (problem.isPresent()) {
            return refused(supplier, PushStatus.INVALID, problem.get());
        }
        Optional<PushResult> notNewer = notNewer(supplier, supplierUpdatedAt(supplier.id()), supplier.updatedAt());
        if (notNewer.isPresent()) {
            return notNewer.get();
        }
        if (!catalog.upsertSupplier(supplier)) {
            return afterLostRace(supplier, supplierUpdatedAt(supplier.id()), supplier.updatedAt());
        }
        return PushResult.applied(supplier.type(), supplier.idText());
    }

    private PushResult applyProduct(PushItem.Product product) {
        Optional<PushReason> problem = timeProblem(product.updatedAt(), product.deletedAt())
                .or(() -> PushRules.product(product.name(), product.description(), product.packageType(),
                        product.unitsPerPackage()));
        if (problem.isPresent()) {
            return refused(product, PushStatus.INVALID, problem.get());
        }
        Optional<PushResult> notNewer = notNewer(product, productUpdatedAt(product.id()), product.updatedAt());
        if (notNewer.isPresent()) {
            return notNewer.get();
        }
        Optional<StoredVersion> supplier = catalog.supplierVersion(product.supplierId());
        if (supplier.isEmpty()) {
            return refused(product, PushStatus.INVALID, PushReason.UNKNOWN_SUPPLIER);
        }
        if (supplier.get().deleted() && product.deletedAt() == null) {
            return refused(product, PushStatus.INVALID, PushReason.SUPPLIER_DELETED);
        }
        if (!catalog.upsertProduct(product)) {
            return afterLostRace(product, productUpdatedAt(product.id()), product.updatedAt());
        }
        return PushResult.applied(product.type(), product.idText());
    }

    private PushResult applySettings(PushItem.Settings changed) {
        Optional<PushReason> problem = timeProblem(changed.updatedAt(), null)
                .or(() -> PushRules.settings(changed.orderHeader()));
        if (problem.isPresent()) {
            return refused(changed, PushStatus.INVALID, problem.get());
        }
        Optional<PushResult> notNewer = notNewer(changed, settings.updatedAt(), changed.updatedAt());
        if (notNewer.isPresent()) {
            return notNewer.get();
        }
        if (!settings.upsert(changed)) {
            return afterLostRace(changed, settings.updatedAt(), changed.updatedAt());
        }
        return PushResult.applied(changed.type(), changed.idText());
    }

    private PushResult applyCountEdit(PushItem.CountEdit edit, Person sender) {
        Optional<PushReason> problem = DeviceTimes.isTooFarAhead(edit.editedAt(), clock.instant())
                ? Optional.of(PushReason.EDITED_AT_IN_FUTURE)
                : PushRules.countEdit(edit.oldQuantity(), edit.newQuantity());
        if (problem.isPresent()) {
            return refused(edit, PushStatus.INVALID, problem.get());
        }
        if (counts.editExists(edit.id())) {
            return refused(edit, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED);
        }
        Optional<UUID> countAuthor = counts.authorOf(edit.countId());
        if (countAuthor.isEmpty()) {
            return refused(edit, PushStatus.INVALID, PushReason.UNKNOWN_COUNT);
        }
        if (!counts.userExists(edit.authorId())) {
            return refused(edit, PushStatus.INVALID, PushReason.UNKNOWN_AUTHOR);
        }
        Person author = new Person(edit.authorId(), counts.isManager(edit.authorId()));
        Optional<PushReason> permission = CountEditRules.permission(author, sender, countAuthor.get());
        if (permission.isPresent()) {
            return forbidden(edit, permission.get());
        }
        if (!catalog.allProductsExist(Set.of(edit.productId()))) {
            return refused(edit, PushStatus.INVALID, PushReason.UNKNOWN_PRODUCT);
        }
        return counts.insertEdit(edit, sender.id()) ? PushResult.applied(edit.type(), edit.idText())
                : refused(edit, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED);
    }

    /** A supplier or product deleted since is fine, as in a count: the order is history. */
    private PushResult applyOrder(PushItem.Order order, UUID senderId) {
        Optional<PushReason> problem = DeviceTimes.isTooFarAhead(order.orderedAt(), clock.instant())
                ? Optional.of(PushReason.ORDERED_AT_IN_FUTURE)
                : PushRules.order(order.message(), order.lines());
        if (problem.isPresent()) {
            return refused(order, PushStatus.INVALID, problem.get());
        }
        if (orders.orderExists(order.id())) {
            return refused(order, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED);
        }
        if (!counts.countExists(order.countId())) {
            return refused(order, PushStatus.INVALID, PushReason.UNKNOWN_COUNT);
        }
        if (catalog.supplierVersion(order.supplierId()).isEmpty()) {
            return refused(order, PushStatus.INVALID, PushReason.UNKNOWN_SUPPLIER);
        }
        if (!catalog.allProductsExist(order.lines().stream().map(OrderLine::productId).collect(Collectors.toSet()))) {
            return refused(order, PushStatus.INVALID, PushReason.UNKNOWN_PRODUCT);
        }
        return orders.insert(order, senderId) ? PushResult.applied(order.type(), order.idText())
                : refused(order, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED);
    }

    private PushResult applyCount(PushItem.Count count, UUID senderId) {
        Optional<PushReason> problem = DeviceTimes.isTooFarAhead(count.countedAt(), clock.instant())
                ? Optional.of(PushReason.COUNTED_AT_IN_FUTURE)
                : PushRules.countTimes(count.startedAt(), count.countedAt())
                        .or(() -> PushRules.count(count.lines().stream()
                                .map(line -> new PushRules.CountLine(line.productId(), line.quantity(), line.note()))
                                .toList()));
        if (problem.isPresent()) {
            return refused(count, PushStatus.INVALID, problem.get());
        }
        if (counts.countExists(count.id())) {
            return refused(count, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED);
        }
        Optional<PushReason> reference = referenceProblem(count);
        if (reference.isPresent()) {
            return refused(count, PushStatus.INVALID, reference.get());
        }
        try {
            if (!counts.insert(count, senderId)) {
                return refused(count, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED);
            }
        } catch (LineIdInUseException e) {
            return refused(count, PushStatus.INVALID, PushReason.ITEM_ID_IN_USE);
        }
        return PushResult.applied(count.type(), count.idText());
    }

    /** What the count refers to must exist; a product deleted since is fine, the count is history. */
    private Optional<PushReason> referenceProblem(PushItem.Count count) {
        if (!counts.userExists(count.authorId())) {
            return Optional.of(PushReason.UNKNOWN_AUTHOR);
        }
        Set<UUID> productIds = count.lines().stream().map(PushItem.Line::productId).collect(Collectors.toSet());
        if (!catalog.allProductsExist(productIds)) {
            return Optional.of(PushReason.UNKNOWN_PRODUCT);
        }
        if (counts.anyLineIdInUse(count.id(), count.lines().stream().map(PushItem.Line::id).toList())) {
            return Optional.of(PushReason.ITEM_ID_IN_USE);
        }
        return Optional.empty();
    }

    private Optional<PushReason> timeProblem(Instant updatedAt, Instant deletedAt) {
        Instant now = clock.instant();
        if (DeviceTimes.isTooFarAhead(updatedAt, now)) {
            return Optional.of(PushReason.UPDATED_AT_IN_FUTURE);
        }
        if (deletedAt != null && DeviceTimes.isTooFarAhead(deletedAt, now)) {
            return Optional.of(PushReason.DELETED_AT_IN_FUTURE);
        }
        return Optional.empty();
    }

    private Optional<Instant> supplierUpdatedAt(UUID id) {
        return catalog.supplierVersion(id).map(StoredVersion::updatedAt);
    }

    private Optional<Instant> productUpdatedAt(UUID id) {
        return catalog.productVersion(id).map(StoredVersion::updatedAt);
    }

    /** The duplicate or stale result when the stored version is not older; empty when this one applies. */
    private static Optional<PushResult> notNewer(PushItem item, Optional<Instant> stored, Instant incoming) {
        return switch (LastWriteWins.decide(stored.orElse(null), incoming)) {
            case APPLY -> Optional.empty();
            case DUPLICATE -> Optional.of(refused(item, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED));
            case STALE -> Optional.of(refused(item, PushStatus.STALE, PushReason.OLDER_THAN_STORED));
        };
    }

    /**
     * The guarded upsert changed nothing: another push stored this version or
     * a newer one in the meantime. Decide again on what it left.
     */
    private static PushResult afterLostRace(PushItem item, Optional<Instant> stored, Instant incoming) {
        return notNewer(item, stored, incoming)
                .orElseThrow(() -> new IllegalStateException("A guarded upsert changed nothing for an older row"));
    }

    private static PushResult forbidden(PushItem item, PushReason reason) {
        return refused(item, PushStatus.FORBIDDEN, reason);
    }

    private static PushResult refused(PushItem item, PushStatus status, PushReason reason) {
        return new PushResult(item.type(), item.idText(), status, reason);
    }

    /** One line per batch, with public ids and counts only (observability.md). */
    private static void log(UUID senderId, List<PushResult> results) {
        Map<PushStatus, Integer> perStatus = new EnumMap<>(PushStatus.class);
        for (PushStatus status : PushStatus.values()) {
            perStatus.put(status, 0);
        }
        results.forEach(result -> perStatus.merge(result.status(), 1, Integer::sum));
        LOG.infof("Sync push by user %s: %d items, %d applied, %d duplicate, %d stale, %d forbidden, %d invalid",
                senderId, results.size(), perStatus.get(PushStatus.APPLIED), perStatus.get(PushStatus.DUPLICATE),
                perStatus.get(PushStatus.STALE), perStatus.get(PushStatus.FORBIDDEN),
                perStatus.get(PushStatus.INVALID));
    }
}
