package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** The 5-minute rule of #57: a device time more than 5 minutes after the server's is refused. */
class DeviceTimesTest {

    private static final Instant NOW = Instant.parse("2026-12-24T10:00:00Z");
    private static final Duration ONE_MILLI = Duration.ofMillis(1);

    @Test
    void theMaximumIsFiveMinutes() {
        assertThat(DeviceTimes.MAX_AHEAD).isEqualTo(Duration.ofMinutes(5));
    }

    @Test
    void aTimeInThePastIsAccepted() {
        assertThat(DeviceTimes.isTooFarAhead(NOW.minus(Duration.ofDays(30)), NOW)).isFalse();
    }

    @Test
    void exactlyFiveMinutesAheadIsAccepted() {
        assertThat(DeviceTimes.isTooFarAhead(NOW.plus(Duration.ofMinutes(5)), NOW)).isFalse();
    }

    @Test
    void oneMillisecondMoreIsRefused() {
        assertThat(DeviceTimes.isTooFarAhead(NOW.plus(Duration.ofMinutes(5)).plus(ONE_MILLI), NOW)).isTrue();
    }
}
