package app.beverageinventory.service.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class PasswordHashesTest {

    private final PasswordHashes hashes = new PasswordHashes();

    @Test
    void aHashMatchesItsPassword() {
        String password = UUID.randomUUID().toString();

        assertThat(hashes.matches(password, hashes.hash(password))).isTrue();
    }

    @Test
    void aHashDoesNotMatchAnotherPassword() {
        String hash = hashes.hash(UUID.randomUUID().toString());

        assertThat(hashes.matches(UUID.randomUUID().toString(), hash)).isFalse();
    }

    @Test
    void hashesAreBcryptAtCostTwelveWithARandomSalt() {
        String password = UUID.randomUUID().toString();

        String first = hashes.hash(password);
        String second = hashes.hash(password);

        assertThat(first).startsWith("$2a$12$").hasSize(60);
        assertThat(second).isNotEqualTo(first);
    }

    /**
     * A test vector of the OpenBSD bcrypt, as published with jBCrypt and
     * crypt_blowfish: a hash made by another implementation must match.
     */
    @Test
    void matchesAHashMadeByAnotherBcryptImplementation() {
        assertThat(hashes.matches(vectorPassword(), "$2a$05$CCCCCCCCCCCCCCCCCCCCC.E5YPO9kmyuRGyh0XouQYb4YMJKvyOeW"))
                .isTrue();
    }

    @Test
    void matchesNoneIsFalse() {
        assertThat(hashes.matchesNone(UUID.randomUUID().toString())).isFalse();
    }

    @Test
    void aStoredValueThatIsNotBcryptIsADataError() {
        assertThatIllegalStateException()
                .isThrownBy(() -> hashes.matches(UUID.randomUUID().toString(), "not-a-bcrypt-hash"));
    }

    private static String vectorPassword() {
        return "U*U";
    }
}
