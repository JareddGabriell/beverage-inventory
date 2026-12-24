package app.beverageinventory.domain;

import static app.beverageinventory.domain.LastWriteWins.Decision.APPLY;
import static app.beverageinventory.domain.LastWriteWins.Decision.DUPLICATE;
import static app.beverageinventory.domain.LastWriteWins.Decision.STALE;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * Last-write-wins on the device's updated_at (#57): a newer version applies,
 * the same one is a duplicate, an older one is stale.
 */
class LastWriteWinsTest {

    private static final Instant STORED = Instant.parse("2026-12-24T10:00:00Z");
    private static final Duration ONE_MILLI = Duration.ofMillis(1);

    @Test
    void aNewEntityApplies() {
        assertThat(LastWriteWins.decide(null, STORED)).isEqualTo(APPLY);
    }

    @Test
    void aNewerVersionApplies() {
        assertThat(LastWriteWins.decide(STORED, STORED.plus(ONE_MILLI))).isEqualTo(APPLY);
    }

    @Test
    void theSameVersionIsADuplicate() {
        assertThat(LastWriteWins.decide(STORED, STORED)).isEqualTo(DUPLICATE);
    }

    @Test
    void anOlderVersionIsStale() {
        assertThat(LastWriteWins.decide(STORED, STORED.minus(ONE_MILLI))).isEqualTo(STALE);
    }
}
