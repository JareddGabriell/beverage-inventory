package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Who can reset a password (#51): every active account with an email (#137),
 * found whatever the case of the address. The rows are committed, because the repository reads
 * them in its own transaction, and deleted after each test.
 */
@QuarkusTest
class PasswordResetRepositoryIT {

    @Inject
    PasswordResetRepository repository;

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;

    @BeforeEach
    void open() {
        users = TestUsers.open(dataSource, hashes);
    }

    @AfterEach
    void close() throws SQLException {
        users.close();
    }

    @Test
    void findsTheActiveManagerWhateverTheCaseOfTheAddress() throws SQLException {
        String email = uniqueEmail();
        UUID id = users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", true, email);

        assertThat(repository.findActiveUser(email.toUpperCase(Locale.ROOT)))
                .hasValue(new UserContact(id, email));
    }

    @Test
    void findsNoInactiveManager() throws SQLException {
        String email = uniqueEmail();
        users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", false, email);

        assertThat(repository.findActiveUser(email)).isEmpty();
    }

    @Test
    void findsAnActiveStaffMemberAndNoInactiveOne() throws SQLException {
        String email = uniqueEmail();
        UUID id = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true, email);

        assertThat(repository.findActiveUser(email)).hasValue(new UserContact(id, email));

        users.deactivate(id);
        assertThat(repository.findActiveUser(email)).isEmpty();
    }

    /** The manager can deactivate a staff member between the check of the code and the new password. */
    @Test
    void completesNoResetOfAnAccountDeactivatedMeanwhile() throws SQLException {
        String email = uniqueEmail();
        UUID id = users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true, email);
        Instant now = Instant.now();
        repository.replacePending(id, "code-hash", now, now.plusSeconds(60));
        users.deactivate(id);

        assertThat(repository.complete(id, "code-hash", "new-hash", now)).isFalse();
    }

    @Test
    void findsNobodyForAnUnknownAddress() {
        assertThat(repository.findActiveUser(uniqueEmail())).isEmpty();
    }

    private static String uniqueEmail() {
        return "reset-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }
}
