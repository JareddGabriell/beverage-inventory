package app.beverageinventory.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * Times set by a device's clock (#57): one more than 5 minutes after the
 * server's time is refused, so a phone with a wrong clock cannot win every
 * later last-write-wins comparison, or pin the latest count of a supplier.
 */
public final class DeviceTimes {

    /** How far ahead of the server a device's clock may be (decisions-and-roadmap.md). */
    public static final Duration MAX_AHEAD = Duration.ofMinutes(5);

    private DeviceTimes() {
    }

    public static boolean isTooFarAhead(Instant deviceTime, Instant serverNow) {
        return deviceTime.isAfter(serverNow.plus(MAX_AHEAD));
    }
}
