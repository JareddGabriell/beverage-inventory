package app.beverageinventory.service.sync;

import app.beverageinventory.domain.DeviceTimes;
import app.beverageinventory.domain.LastWriteWins;
import app.beverageinventory.domain.PushItem;
import app.beverageinventory.domain.PushReason;
import app.beverageinventory.domain.PushRules;
import app.beverageinventory.domain.PushStatus;
import app.beverageinventory.repository.CatalogRepository;
import app.beverageinventory.repository.LineIdInUseException;
import app.beverageinventory.repository.StockCountRepository;
import app.beverageinventory.repository.StoredVersion;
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
 * <p>The catalog items are applied before the counts, so a count can refer
 * to a product created in the same batch; the results keep the order of the
 * items. Permissions come from the sender's token, never from the payload.
 */
@ApplicationScoped
public class SyncPushService {

    private static final Logger LOG = Logger.getLogger(SyncPushService.class);

    private final CatalogRepository catalog;
    private final StockCountRepository counts;
    private final Clock clock;

    SyncPushService(CatalogRepository catalog, StockCountRepository counts, Clock clock) {
        this.catalog = catalog;
        this.counts = counts;
        this.clock = clock;
    }

    /**
     * Applies the items and returns one result per item, in the order of the items.
     *
     * @param senderId the user of the access token, recorded as the sender of each count
     * @param manager  whether the sender is the manager, who alone edits the catalog
     * @return one result per item, in the order of the items
     */
    public List<PushResult> push(UUID senderId, boolean manager, List<PushItem> items) {
        PushResult[] results = new PushResult[items.size()];
        for (int i = 0; i < items.size(); i++) {
            if (!(items.get(i) instanceof PushItem.Count)) {
                results[i] = applyCatalog(items.get(i), manager);
            }
        }
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i) instanceof PushItem.Count count) {
                results[i] = applyCount(count, senderId);
            }
        }
        List<PushResult> all = List.of(results);
        log(senderId, all);
        return all;
    }

    private PushResult applyCatalog(PushItem item, boolean manager) {
        return switch (item) {
            case PushItem.Malformed malformed -> refused(malformed, PushStatus.INVALID, PushReason.MALFORMED_ITEM);
            case PushItem.Supplier supplier when !manager -> forbidden(supplier);
            case PushItem.Product product when !manager -> forbidden(product);
            case PushItem.Supplier supplier -> applySupplier(supplier);
            case PushItem.Product product -> applyProduct(product);
            case PushItem.Count _ -> throw new IllegalArgumentException("counts are applied after the catalog");
        };
    }

    private PushResult applySupplier(PushItem.Supplier supplier) {
        Optional<PushReason> problem = timeProblem(supplier.updatedAt(), supplier.deletedAt())
                .or(() -> PushRules.supplier(supplier.name(), supplier.whatsapp(), supplier.notes()));
        if (problem.isPresent()) {
            return refused(supplier, PushStatus.INVALID, problem.get());
        }
        Optional<PushResult> notNewer = notNewer(supplier, catalog.supplierVersion(supplier.id()), supplier.updatedAt());
        if (notNewer.isPresent()) {
            return notNewer.get();
        }
        if (!catalog.upsertSupplier(supplier)) {
            return afterLostRace(supplier, catalog.supplierVersion(supplier.id()), supplier.updatedAt());
        }
        return PushResult.applied(supplier.type(), supplier.idText());
    }

    private PushResult applyProduct(PushItem.Product product) {
        Optional<PushReason> problem = timeProblem(product.updatedAt(), product.deletedAt())
                .or(() -> PushRules.product(product.name(), product.description(), product.unitsPerPackage(),
                        product.minStock(), product.targetStock()));
        if (problem.isPresent()) {
            return refused(product, PushStatus.INVALID, problem.get());
        }
        Optional<PushResult> notNewer = notNewer(product, catalog.productVersion(product.id()), product.updatedAt());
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
            return afterLostRace(product, catalog.productVersion(product.id()), product.updatedAt());
        }
        return PushResult.applied(product.type(), product.idText());
    }

    private PushResult applyCount(PushItem.Count count, UUID senderId) {
        Optional<PushReason> problem = DeviceTimes.isTooFarAhead(count.countedAt(), clock.instant())
                ? Optional.of(PushReason.COUNTED_AT_IN_FUTURE)
                : PushRules.count(count.lines().stream()
                        .map(line -> new PushRules.CountLine(line.productId(), line.quantity(), line.note()))
                        .toList());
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

    /** What the count refers to must exist; a supplier or product deleted since is fine, the count is history. */
    private Optional<PushReason> referenceProblem(PushItem.Count count) {
        if (!counts.userExists(count.authorId())) {
            return Optional.of(PushReason.UNKNOWN_AUTHOR);
        }
        if (catalog.supplierVersion(count.supplierId()).isEmpty()) {
            return Optional.of(PushReason.UNKNOWN_SUPPLIER);
        }
        Set<UUID> productIds = count.lines().stream().map(PushItem.Line::productId).collect(Collectors.toSet());
        Map<UUID, UUID> suppliers = catalog.suppliersOfProducts(productIds);
        if (suppliers.size() < productIds.size()) {
            return Optional.of(PushReason.UNKNOWN_PRODUCT);
        }
        if (suppliers.values().stream().anyMatch(supplier -> !supplier.equals(count.supplierId()))) {
            return Optional.of(PushReason.PRODUCT_OF_ANOTHER_SUPPLIER);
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

    /** The duplicate or stale result when the stored version is not older; empty when this one applies. */
    private static Optional<PushResult> notNewer(PushItem item, Optional<StoredVersion> stored, Instant incoming) {
        return switch (LastWriteWins.decide(stored.map(StoredVersion::updatedAt).orElse(null), incoming)) {
            case APPLY -> Optional.empty();
            case DUPLICATE -> Optional.of(refused(item, PushStatus.DUPLICATE, PushReason.ALREADY_APPLIED));
            case STALE -> Optional.of(refused(item, PushStatus.STALE, PushReason.OLDER_THAN_STORED));
        };
    }

    /**
     * The guarded upsert changed nothing: another push stored this version or
     * a newer one in the meantime. Decide again on what it left.
     */
    private static PushResult afterLostRace(PushItem item, Optional<StoredVersion> stored, Instant incoming) {
        return notNewer(item, stored, incoming)
                .orElseThrow(() -> new IllegalStateException("A guarded upsert changed nothing for an older row"));
    }

    private static PushResult forbidden(PushItem item) {
        return refused(item, PushStatus.FORBIDDEN, PushReason.STAFF_CANNOT_EDIT_CATALOG);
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
