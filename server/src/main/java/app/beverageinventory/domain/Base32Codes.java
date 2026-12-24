package app.beverageinventory.domain;

import java.util.random.RandomGenerator;

/**
 * Codes people type: characters of the RFC 4648 base32 alphabet, 5 random
 * bits each, shown in groups of 4 joined by hyphens. The alphabet has no 0, 1,
 * 8 or 9, so no digit can be read as a letter. Shared by the install code
 * (#50) and the invite code (#52).
 */
final class Base32Codes {

    static final String ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private static final int GROUP = 4;

    private Base32Codes() {
    }

    /** {@code length} characters drawn from the generator, with a hyphen after every 4. */
    static String generate(RandomGenerator random, int length) {
        StringBuilder code = new StringBuilder(length + length / GROUP);
        for (int i = 0; i < length; i++) {
            if (i > 0 && i % GROUP == 0) {
                code.append('-');
            }
            code.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return code.toString();
    }

    /** Whether every character of the normalized code is in the alphabet. */
    static boolean isInAlphabet(String code) {
        return code.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0);
    }
}
