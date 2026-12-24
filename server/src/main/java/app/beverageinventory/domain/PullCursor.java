package app.beverageinventory.domain;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A position in the change order of GET /sync/pull (#58): the transaction
 * that wrote a change, then its change_seq. The app gets it as an opaque
 * text and sends it back unchanged (offline-sync.md).
 *
 * <p>The transaction comes first because change_seq alone is not safe: it is
 * taken when a row is written, not when its transaction commits (the LANDMINE
 * in V1). Ordered by transaction, every change before a cursor belongs to a
 * transaction that had finished when the cursor was issued, so no change can
 * appear behind it later.
 *
 * @param transaction the 64-bit id (xid8) of the transaction that wrote the change
 * @param sequence    the change_seq of the change
 */
public record PullCursor(long transaction, long sequence) implements Comparable<PullCursor> {

    /** Before every change: the position of a device that never pulled. */
    public static final PullCursor START = new PullCursor(0, 0);

    private static final Comparator<PullCursor> ORDER = Comparator.comparingLong(PullCursor::transaction)
            .thenComparingLong(PullCursor::sequence);

    /** Format version 1; a later format gets its own prefix, while this one keeps reading. */
    private static final Pattern V1 = Pattern.compile("v1\\.(0|[1-9][0-9]{0,18})\\.(0|[1-9][0-9]{0,18})");

    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();

    public PullCursor {
        if (transaction < 0 || sequence < 0) {
            throw new IllegalArgumentException("A pull position is never negative");
        }
    }

    /** The text the app stores, URL-safe. */
    public String encode() {
        return ENCODER.encodeToString(("v1." + transaction + "." + sequence).getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * The position of a text that {@link #encode()} produced.
     *
     * @return empty for any other text, a different encoding of a valid one included
     */
    public static Optional<PullCursor> decode(String text) {
        if (text == null || text.isEmpty()) {
            return Optional.empty();
        }
        String plain;
        try {
            plain = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        Matcher matcher = V1.matcher(plain);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            PullCursor cursor = new PullCursor(Long.parseLong(matcher.group(1)), Long.parseLong(matcher.group(2)));
            return cursor.encode().equals(text) ? Optional.of(cursor) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    @Override
    public int compareTo(PullCursor other) {
        return ORDER.compare(this, other);
    }
}
