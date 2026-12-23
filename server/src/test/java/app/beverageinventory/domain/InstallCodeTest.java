package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * The install code of #50: 20 base32 characters (RFC 4648 alphabet, 100
 * bits), shown in groups of 4 and accepted whatever the case, hyphens and
 * spaces (decided on #50, 2026-12-23).
 */
class InstallCodeTest {

    @Test
    void eachCharacterIsOneDrawFromTheBase32AlphabetInGroupsOfFour() {
        assertThat(InstallCode.generate(sequence(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19)))
                .isEqualTo("ABCD-EFGH-IJKL-MNOP-QRST");
        assertThat(InstallCode.generate(sequence(20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 0, 0, 0, 0, 0, 0, 0, 0)))
                .isEqualTo("UVWX-YZ23-4567-AAAA-AAAA");
    }

    @Test
    void aGeneratedCodeHasTwentyCharactersOfTheAlphabet() {
        String code = InstallCode.generate(new SecureRandom());

        assertThat(code).matches("[A-Z2-7]{4}(-[A-Z2-7]{4}){4}");
        assertThat(InstallCode.normalize(code)).hasSize(InstallCode.LENGTH);
    }

    @Test
    void normalizingIgnoresCaseHyphensAndSpaces() {
        assertThat(InstallCode.normalize(" abcd-EFGH ijkl-mnop\tqrst ")).isEqualTo("ABCDEFGHIJKLMNOPQRST");
    }

    @Test
    void normalizingKeepsEveryOtherCharacter() {
        assertThat(InstallCode.normalize("ab_c.1")).isEqualTo("AB_C.1");
    }

    /** A generator whose nextInt(bound) returns the given values in order. */
    private static RandomGenerator sequence(int... values) {
        AtomicInteger index = new AtomicInteger();
        return new RandomGenerator() {
            @Override
            public long nextLong() {
                throw new UnsupportedOperationException("only nextInt(bound) is drawn");
            }

            @Override
            public int nextInt(int bound) {
                assertThat(bound).as("bound of the draw").isEqualTo(32);
                return values[index.getAndIncrement()];
            }
        };
    }
}
