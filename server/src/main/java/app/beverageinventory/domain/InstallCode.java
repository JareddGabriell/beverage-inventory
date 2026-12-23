package app.beverageinventory.domain;

import java.util.Locale;
import java.util.random.RandomGenerator;

/**
 * The install code that opens the manager sign-up (#50): 20 characters of
 * the RFC 4648 base32 alphabet, 5 random bits each (100 bits), shown in
 * groups of 4 such as {@code ABCD-EFGH-IJKL-MNOP-QRST}. A typed code is
 * accepted whatever its case, hyphens and spaces (decided on #50, 2026-12-23).
 */
public final class InstallCode {

    /** Characters of a code, without the hyphens. */
    public static final int LENGTH = 20;

    private static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final int GROUP = 4;

    private InstallCode() {
    }

    /** A new code, drawn from the generator: pass a {@link java.security.SecureRandom}. */
    public static String generate(RandomGenerator random) {
        StringBuilder code = new StringBuilder(LENGTH + LENGTH / GROUP);
        for (int i = 0; i < LENGTH; i++) {
            if (i > 0 && i % GROUP == 0) {
                code.append('-');
            }
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    /** The code as it is compared: upper case, without hyphens and whitespace. */
    public static String normalize(String typed) {
        StringBuilder code = new StringBuilder(typed.length());
        typed.codePoints()
                .filter(c -> c != '-' && !Character.isWhitespace(c))
                .forEach(code::appendCodePoint);
        return code.toString().toUpperCase(Locale.ROOT);
    }
}
