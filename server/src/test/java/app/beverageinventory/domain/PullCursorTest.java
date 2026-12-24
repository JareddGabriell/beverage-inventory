package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The pull cursor (#58): a position in the change order, opaque to the app.
 * A cursor the server issued reads back to the same position; anything else
 * is refused.
 */
class PullCursorTest {

    @Test
    void aCursorReadsBackToTheSamePosition() {
        PullCursor cursor = new PullCursor(7_000_001L, 42L);

        assertThat(PullCursor.decode(cursor.encode())).contains(cursor);
    }

    @Test
    void theLargestPositionReadsBack() {
        PullCursor cursor = new PullCursor(Long.MAX_VALUE, Long.MAX_VALUE);

        assertThat(PullCursor.decode(cursor.encode())).contains(cursor);
    }

    @Test
    void theStartReadsBack() {
        assertThat(PullCursor.decode(PullCursor.START.encode())).contains(PullCursor.START);
    }

    @Test
    void theCursorDoesNotShowTheNumbersInClear() {
        String text = new PullCursor(7_000_001L, 42L).encode();

        assertThat(text).doesNotContain("7000001").doesNotContain("42").matches("[A-Za-z0-9_-]+");
    }

    @Test
    void positionsAreOrderedByTransactionThenSequence() {
        PullCursor earlierTransaction = new PullCursor(10, 900);
        PullCursor laterTransaction = new PullCursor(11, 5);
        PullCursor laterInTheSameTransaction = new PullCursor(11, 6);

        assertThat(earlierTransaction).isLessThan(laterTransaction);
        assertThat(laterTransaction).isLessThan(laterInTheSameTransaction);
        assertThat(laterTransaction).isEqualByComparingTo(new PullCursor(11, 5));
    }

    @Test
    void aPositionIsNeverNegative() {
        assertThatIllegalArgumentException().isThrownBy(() -> new PullCursor(-1, 0));
        assertThatIllegalArgumentException().isThrownBy(() -> new PullCursor(0, -1));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"not a cursor", "!!!!", "MToyOjM", "djE6MToy", "djEuMQ", "djEuMS4yLjM", "djEuLTEuMg",
        "djEuMS4tMg", "djEuMDEuMg", "djEuMS4wMg", "djEuYS4y", "djIuMS4y", "djEuOTIyMzM3MjAzNjg1NDc3NTgwOC4x",
        "djEuMS4y=", "djEuMS4y\n"})
    void anyOtherTextIsRefused(String text) {
        assertThat(PullCursor.decode(text)).isEmpty();
    }

    @Test
    void aNonCanonicalEncodingOfAValidCursorIsRefused() {
        // Seven bytes ("v1.1.23"), so the padded form differs from the canonical one.
        String canonical = new PullCursor(1, 23).encode();
        String padded = Base64.getUrlEncoder().encodeToString(
                Base64.getUrlDecoder().decode(canonical));

        assertThat(padded).isNotEqualTo(canonical);
        assertThat(PullCursor.decode(padded)).isEmpty();
    }

    @Test
    void theRefusedSamplesAreWhatTheirNamesSay() {
        // Guards the samples above: each decodes to the text it stands for.
        assertThat(decoded("djEuMToy")).isEqualTo("v1.1:2");
        assertThat(decoded("djIuMS4y")).isEqualTo("v2.1.2");
        assertThat(decoded("djEuOTIyMzM3MjAzNjg1NDc3NTgwOC4x")).isEqualTo("v1.9223372036854775808.1");
        assertThat(decoded("djEuMDEuMg")).isEqualTo("v1.01.2");
        assertThat(new PullCursor(1, 2).encode()).isEqualTo("djEuMS4y");
    }

    private static String decoded(String text) {
        return new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII);
    }
}
