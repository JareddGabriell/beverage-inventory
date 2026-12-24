package app.beverageinventory.domain;

import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * The staff invite code (#52): 12 characters of the RFC 4648 base32 alphabet,
 * 5 random bits each, shown in groups of 4 such as {@code ABCD-EFGH-IJKL}.
 * The first 4 characters, the lookup, find the invite and are stored as they
 * are; the other 8, the secret (40 bits), are stored as a bcrypt hash. A
 * typed code is accepted whatever its case, hyphens and spaces, like the
 * install code (decided on #52, 2026-12-24).
 */
public final class InviteCode {

    /** Characters of the lookup, the part that finds the invite. */
    public static final int LOOKUP_LENGTH = 4;

    /** Characters of the secret, the part that proves the code. */
    public static final int SECRET_LENGTH = 8;

    private static final int LENGTH = LOOKUP_LENGTH + SECRET_LENGTH;

    private InviteCode() {
    }

    /** A new code, drawn from the generator: pass a {@link java.security.SecureRandom}. */
    public static String generate(RandomGenerator random) {
        return Base32Codes.generate(random, LENGTH);
    }

    /**
     * The lookup and the secret of a typed code, normalized as
     * {@link InstallCode#normalize} does; empty when it is not 12 characters
     * of the alphabet once normalized.
     */
    public static Optional<Parts> parse(String typed) {
        String code = InstallCode.normalize(typed);
        if (code.length() != LENGTH || !Base32Codes.isInAlphabet(code)) {
            return Optional.empty();
        }
        return Optional.of(new Parts(code.substring(0, LOOKUP_LENGTH), code.substring(LOOKUP_LENGTH)));
    }

    /** The two parts of a code: {@code lookup} finds the invite, {@code secret} is checked against its hash. */
    public record Parts(String lookup, String secret) {

        /** Leaves both parts out, so a log line cannot carry the code (security.md). */
        @Override
        public String toString() {
            return "InviteCode.Parts[]";
        }
    }
}
