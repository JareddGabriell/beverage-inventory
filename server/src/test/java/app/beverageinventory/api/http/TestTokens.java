package app.beverageinventory.api.http;

import io.smallrye.jwt.build.Jwt;
import io.smallrye.jwt.build.JwtClaimsBuilder;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Access tokens for the *IT tests, signed with the key pair that
 * smallrye-jwt generates in the test profile, the key the server verifies
 * with. A token can also be signed with another key, to check that the server
 * refuses it.
 */
public final class TestTokens {

    /** The issuer the server puts in its tokens and requires (application.properties). */
    public static final String ISSUER = "beverage-inventory";

    private TestTokens() {
    }

    public static String valid(UUID subject, String role) {
        return claims(subject, role).expiresIn(Duration.ofMinutes(15)).sign();
    }

    public static String expired(UUID subject, String role) {
        Instant issuedAt = Instant.now().minus(Duration.ofHours(2));
        return claims(subject, role).issuedAt(issuedAt).expiresAt(issuedAt.plus(Duration.ofMinutes(15))).sign();
    }

    public static String fromAnotherIssuer(UUID subject, String role) {
        return Jwt.issuer("someone-else").subject(subject.toString()).groups(role)
                .expiresIn(Duration.ofMinutes(15)).sign();
    }

    public static String signedWithAnotherKey(UUID subject, String role) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return claims(subject, role).expiresIn(Duration.ofMinutes(15))
                    .sign(generator.generateKeyPair().getPrivate());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("the JDK has no RSA key generator", e);
        }
    }

    private static JwtClaimsBuilder claims(UUID subject, String role) {
        return Jwt.issuer(ISSUER).subject(subject.toString()).groups(role);
    }
}
