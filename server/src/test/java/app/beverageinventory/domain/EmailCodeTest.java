package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/** The code sent by email: 6 digits, 15 minutes and 5 attempts, for every email the server sends (#50, #137). */
class EmailCodeTest {

    @Test
    void aCodeKeepsItsLeadingZeros() {
        assertThat(EmailCode.generate(drawing(42))).isEqualTo("000042");
    }

    @Test
    void theHighestCodeHasSixDigits() {
        assertThat(EmailCode.generate(drawing(999_999))).isEqualTo("999999");
    }

    @Test
    void itIsValidFor15MinutesAndTakes5Attempts() {
        assertThat(EmailCode.VALIDITY).isEqualTo(Duration.ofMinutes(15));
        assertThat(EmailCode.MAX_ATTEMPTS).isEqualTo(5);
    }

    /** A generator that draws the value, and refuses a range that is not every 6-digit code. */
    private static RandomGenerator drawing(int value) {
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new AssertionError("the code draws one int");
            }

            @Override
            public int nextInt(int bound) {
                assertThat(bound).isEqualTo(1_000_000);
                return value;
            }
        };
    }
}
