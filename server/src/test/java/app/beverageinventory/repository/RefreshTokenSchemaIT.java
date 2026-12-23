package app.beverageinventory.repository;

import static app.beverageinventory.repository.SchemaRows.AT;
import static app.beverageinventory.repository.SchemaRows.CHECK;
import static app.beverageinventory.repository.SchemaRows.FOREIGN_KEY;
import static app.beverageinventory.repository.SchemaRows.NOT_NULL;
import static app.beverageinventory.repository.SchemaRows.UNIQUE;
import static app.beverageinventory.repository.SchemaRows.assertRejected;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Constraints of refresh_token_family and refresh_token (#48). Each test runs in a transaction that is rolled back. */
@QuarkusTest
class RefreshTokenSchemaIT {

    private static final Instant EXPIRES = AT.plus(Duration.ofDays(30));
    private static final SecureRandom RANDOM = new SecureRandom();

    @Inject
    DataSource dataSource;

    private SchemaRows rows;

    @BeforeEach
    void open() throws SQLException {
        rows = SchemaRows.open(dataSource);
    }

    @AfterEach
    void close() throws SQLException {
        rows.close();
    }

    @Test
    void acceptsAFamilyWithTokens() {
        assertThatCode(() -> {
            UUID family = rows.refreshTokenFamily(rows.staff("ana"));
            rows.refreshToken(family, sha256Sized(), AT, EXPIRES);
            rows.refreshToken(family, sha256Sized(), AT.plusSeconds(1), AT.plusSeconds(2));
        }).doesNotThrowAnyException();
    }

    @Test
    void rejectsAFamilyOfAnUnknownUser() {
        assertRejected(FOREIGN_KEY, "refresh_token_family_user_fk", () -> rows.refreshTokenFamily(UUID.randomUUID()));
    }

    @Test
    void rejectsATokenOfAnUnknownFamily() {
        assertRejected(FOREIGN_KEY, "refresh_token_family_fk",
                () -> rows.refreshToken(UUID.randomUUID(), sha256Sized(), AT, EXPIRES));
    }

    @Test
    void rejectsTheSameHashTwice() throws SQLException {
        UUID family = rows.refreshTokenFamily(rows.staff("ana"));
        byte[] hash = sha256Sized();
        rows.refreshToken(family, hash, AT, EXPIRES);

        assertRejected(UNIQUE, "refresh_token_token_hash_key", () -> rows.refreshToken(family, hash, AT, EXPIRES));
    }

    /** Only a SHA-256 hash fits, so the token itself cannot be stored by mistake. */
    @Test
    void rejectsAHashThatIsNot32Bytes() throws SQLException {
        UUID family = rows.refreshTokenFamily(rows.staff("ana"));

        assertRejected(CHECK, "refresh_token_token_hash_check",
                () -> rows.refreshToken(family, new byte[43], AT, EXPIRES));
    }

    @Test
    void rejectsATokenThatExpiresWhenItIsIssued() throws SQLException {
        UUID family = rows.refreshTokenFamily(rows.staff("ana"));

        assertRejected(CHECK, "refresh_token_expiry_check", () -> rows.refreshToken(family, sha256Sized(), AT, AT));
    }

    @Test
    void rejectsATokenWithoutAHash() throws SQLException {
        UUID family = rows.refreshTokenFamily(rows.staff("ana"));

        assertRejected(NOT_NULL, "token_hash", () -> rows.refreshToken(family, null, AT, EXPIRES));
    }

    private static byte[] sha256Sized() {
        byte[] hash = new byte[32];
        RANDOM.nextBytes(hash);
        return hash;
    }
}
