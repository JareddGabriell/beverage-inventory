package app.beverageinventory.service.auth;

import jakarta.inject.Singleton;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.UUID;
import org.wildfly.security.password.PasswordFactory;
import org.wildfly.security.password.WildFlyElytronPasswordProvider;
import org.wildfly.security.password.interfaces.BCryptPassword;
import org.wildfly.security.password.spec.EncryptablePasswordSpec;
import org.wildfly.security.password.spec.IteratedSaltedPasswordAlgorithmSpec;
import org.wildfly.security.password.util.ModularCrypt;

/**
 * bcrypt password hashes (security.md), through WildFly Elytron, the library
 * Quarkus maintains for its own password handling.
 *
 * <p>LANDMINE: Elytron's own {@code PasswordFactory.verify} compares the
 * hashes with {@code Arrays.equals}, which returns at the first different
 * byte. {@link #matches} hashes the guess with the stored salt and cost and
 * compares in constant time with {@link MessageDigest#isEqual} instead. Do not
 * replace it with {@code verify}.
 */
@Singleton
public final class PasswordHashes {

    /** bcrypt cost: 2^12 rounds, about a quarter of a second per hash on a small server. */
    static final int COST = 12;

    private final PasswordFactory factory;
    private final SecureRandom random = new SecureRandom();

    /** A hash of no one's password, checked when the username is unknown. */
    private final String standIn;

    public PasswordHashes() {
        try {
            factory = PasswordFactory.getInstance(BCryptPassword.ALGORITHM_BCRYPT,
                    WildFlyElytronPasswordProvider.getInstance());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("bcrypt is not available", e);
        }
        standIn = hash(UUID.randomUUID().toString());
    }

    /** A new bcrypt hash of the password, with a random salt, in the $2a$ modular crypt format. */
    public String hash(String password) {
        byte[] salt = new byte[BCryptPassword.BCRYPT_SALT_SIZE];
        random.nextBytes(salt);
        try {
            return ModularCrypt.encodeAsString(hash(password, COST, salt));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("bcrypt could not hash a password", e);
        }
    }

    /** Whether the password matches the stored hash, compared in constant time. */
    public boolean matches(String password, String storedHash) {
        try {
            BCryptPassword stored = (BCryptPassword) factory.translate(ModularCrypt.decode(storedHash));
            BCryptPassword guess = hash(password, stored.getIterationCount(), stored.getSalt());
            return MessageDigest.isEqual(stored.getHash(), guess.getHash());
        } catch (GeneralSecurityException e) {
            // The message would not carry the hash, but the stored value is
            // not a bcrypt hash at all: a data error, not a failed login.
            throw new IllegalStateException("A stored password hash is not a valid bcrypt hash", e);
        }
    }

    /**
     * Spends the time of a {@link #matches} on a stand-in hash, for a username
     * that does not exist, so the response time does not tell which usernames
     * exist. Always false.
     */
    public boolean matchesNone(String password) {
        matches(password, standIn);
        return false;
    }

    private BCryptPassword hash(String password, int cost, byte[] salt) throws GeneralSecurityException {
        return (BCryptPassword) factory.generatePassword(new EncryptablePasswordSpec(
                password.toCharArray(), new IteratedSaltedPasswordAlgorithmSpec(cost, salt)));
    }
}
