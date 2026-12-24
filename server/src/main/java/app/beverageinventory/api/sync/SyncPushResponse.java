package app.beverageinventory.api.sync;

import app.beverageinventory.service.sync.PushResult;
import java.util.List;
import java.util.Locale;

/** The answer to a push: one result per item, in the order of the items. */
public record SyncPushResponse(String version, List<Result> results) {

    public SyncPushResponse {
        results = List.copyOf(results);
    }

    /**
     * The result of one item.
     *
     * @param result applied, duplicate, stale, forbidden or invalid
     * @param reason a stable code (domain.PushReason), null when the item applied
     */
    public record Result(String type, String id, String result, String reason) {
    }

    static SyncPushResponse of(String version, List<PushResult> results) {
        return new SyncPushResponse(version, results.stream()
                .map(result -> new Result(result.type(), result.id(), result.status().name().toLowerCase(Locale.ROOT),
                        result.reason() == null ? null : result.reason().name()))
                .toList());
    }
}
