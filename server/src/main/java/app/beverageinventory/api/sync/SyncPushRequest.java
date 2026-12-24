package app.beverageinventory.api.sync;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A batch of POST /sync/push (#57): the payload version and at most 200
 * items. Only these two can refuse the whole request; an item that cannot be
 * read gets its own result (PushItemReader), so one bad entry never blocks a
 * device's queue.
 *
 * <p>LANDMINE: a new payload version needs a new value here and its own
 * reader, while v1 keeps working: app builds that send v1 stay installed on
 * the phones for a while (offline-sync.md).
 */
public record SyncPushRequest(
        @NotNull @Pattern(regexp = "v1") String version,
        @NotNull @Size(max = 200) List<PushItemRequest> items) {

    /** A copy that keeps null elements: PushItemReader turns each into a malformed item. */
    public SyncPushRequest {
        items = items == null ? null : Collections.unmodifiableList(new ArrayList<>(items));
    }

    /** Leaves the items out: they can hold personal data (security.md). */
    @Override
    public String toString() {
        return "SyncPushRequest[version=" + version + ", items=" + (items == null ? 0 : items.size()) + "]";
    }
}
