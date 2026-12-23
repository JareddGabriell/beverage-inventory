package app.beverageinventory.service.auth;

import io.smallrye.jwt.build.Jwt;
import jakarta.enterprise.context.ApplicationScoped;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/**
 * Issues the access JWT (#47): the subject is the user's public id and the
 * groups claim holds the role, which @RolesAllowed checks. The issuer and the
 * signing key come from the configuration (application.properties).
 *
 * <p>LANDMINE: smallrye-jwt reads the signing key only when it signs the
 * first token, so without the constructor parameter below a server with no
 * JWT_PRIVATE_KEY would start and fail on the first login. Quarkus checks every
 * {@code @ConfigProperty} injection point at startup, so the parameter makes a
 * missing key stop the startup instead. The value itself is not kept.
 */
@ApplicationScoped
public class AccessTokens {

    static final Duration LIFESPAN = Duration.ofMinutes(15);

    AccessTokens(@ConfigProperty(name = "smallrye.jwt.sign.key") String signingKey) {
        // Only checked: smallrye-jwt reads the key from the configuration itself.
    }

    public AccessToken issue(UUID userId, String role) {
        String token = Jwt.claims()
                .subject(userId.toString())
                .groups(Set.of(role))
                .expiresIn(LIFESPAN)
                .sign();
        return new AccessToken(token, LIFESPAN);
    }
}
