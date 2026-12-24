package app.beverageinventory.repository;

import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Who can reset a password (#51): only the active manager, found by email
 * whatever its case. The rows are committed, because the repository reads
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

        assertThat(repository.findActiveManager(email.toUpperCase(Locale.ROOT)))
                .hasValue(new ManagerContact(id, TestUsers.NAME, email));
    }

    @Test
    void findsNoInactiveManager() throws SQLException {
        String email = uniqueEmail();
        users.create(TestUsers.uniqueUsername("gerente"), TestUsers.randomPassword(), "manager", false, email);

        assertThat(repository.findActiveManager(email)).isEmpty();
    }

    @Test
    void findsNoStaffMember() throws SQLException {
        String email = uniqueEmail();
        users.create(TestUsers.uniqueUsername("equipe"), TestUsers.randomPassword(), "staff", true, email);

        assertThat(repository.findActiveManager(email)).isEmpty();
    }

    @Test
    void findsNobodyForAnUnknownAddress() {
        assertThat(repository.findActiveManager(uniqueEmail())).isEmpty();
    }

    private static String uniqueEmail() {
        return "reset-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }
}
