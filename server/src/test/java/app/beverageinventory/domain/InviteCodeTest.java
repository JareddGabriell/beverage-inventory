package app.beverageinventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.SecureRandom;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

/**
 * The staff invite code of #52: 12 characters of the RFC 4648 base32
 * alphabet, shown in groups of 4. The first 4 find the invite, the other 8
 * are the secret, stored hashed. A typed code is accepted whatever its case,
 * hyphens and spaces (decided on #52, 2026-12-24).
 */
class InviteCodeTest {

    @Test
    void eachCharacterIsOneDrawFromTheBase32AlphabetInGroupsOfFour() {
        assertThat(InviteCode.generate(sequence(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)))
                .isEqualTo("ABCD-EFGH-IJKL");
        assertThat(InviteCode.generate(sequence(20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31)))
                .isEqualTo("UVWX-YZ23-4567");
    }

    @Test
    void aGeneratedCodeHasTwelveCharactersOfTheAlphabet() {
        String code = InviteCode.generate(new SecureRandom());

        assertThat(code).matches("[A-Z2-7]{4}-[A-Z2-7]{4}-[A-Z2-7]{4}");
    }

    @Test
    void theFirstFourCharactersFindTheInviteAndTheOtherEightAreTheSecret() {
        assertThat(InviteCode.parse("ABCD-EFGH-IJKL"))
                .contains(new InviteCode.Parts("ABCD", "EFGHIJKL"));
    }

    @Test
    void aGeneratedCodeParsesIntoItsOwnCharacters() {
        String code = InviteCode.generate(new SecureRandom());

        Optional<InviteCode.Parts> parts = InviteCode.parse(code);

        assertThat(parts).isPresent();
        assertThat(parts.get().lookup() + parts.get().secret()).isEqualTo(code.replace("-", ""));
    }

    @Test
    void parsingIgnoresCaseHyphensAndSpaces() {
        assertThat(InviteCode.parse(" abcd efgh-IJkl\t"))
                .contains(new InviteCode.Parts("ABCD", "EFGHIJKL"));
    }

    @Test
    void aCodeOfAnotherLengthDoesNotParse() {
        assertThat(InviteCode.parse("ABCD-EFGH-IJK")).isEmpty();
        assertThat(InviteCode.parse("ABCD-EFGH-IJKLM")).isEmpty();
        assertThat(InviteCode.parse("")).isEmpty();
    }

    @Test
    void aCodeWithACharacterOutsideTheAlphabetDoesNotParse() {
        // 0, 1, 8 and 9 are not base32 digits; neither is any punctuation.
        assertThat(InviteCode.parse("ABCD-EFGH-IJK0")).isEmpty();
        assertThat(InviteCode.parse("ABCD-EFGH-IJK1")).isEmpty();
        assertThat(InviteCode.parse("8BCD-EFGH-IJKL")).isEmpty();
        assertThat(InviteCode.parse("ABCD-EF9H-IJKL")).isEmpty();
        assertThat(InviteCode.parse("ABCD-EFGH-IJK_")).isEmpty();
    }

    @Test
    void theLookupAndTheSecretAreNeverPrinted() {
        assertThat(new InviteCode.Parts("ABCD", "EFGHIJKL").toString())
                .doesNotContain("ABCD").doesNotContain("EFGHIJKL");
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
