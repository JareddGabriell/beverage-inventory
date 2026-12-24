package app.beverageinventory.api.sync;

import static app.beverageinventory.api.sync.SyncPulls.currentCursor;
import static app.beverageinventory.api.sync.SyncPulls.keys;
import static app.beverageinventory.api.sync.SyncPulls.pullAll;
import static org.assertj.core.api.Assertions.assertThat;

import app.beverageinventory.api.auth.TestUsers;
import app.beverageinventory.service.auth.PasswordHashes;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The LANDMINE of V1 (#58): change_seq is taken when a row is written, not
 * when its transaction commits, so changes become visible out of sequence
 * order. A device that pages while a transaction is still open must never
 * skip that transaction's changes once it commits.
 *
 * <p>Each test holds two transactions open on their own connections and
 * commits them in an order a naive change_seq cursor gets wrong.
 */
@QuarkusTest
class SyncPullLateCommitIT {

    private static final String INSERT_SUPPLIER =
            "INSERT INTO supplier (id, name, updated_at) VALUES (?, 'Distribuidora Teste', now())";

    @Inject
    DataSource dataSource;

    @Inject
    PasswordHashes hashes;

    private TestUsers users;
    private SyncRows rows;
    private SyncActors actors;

    @BeforeEach
    void setUp() throws SQLException {
        users = TestUsers.open(dataSource, hashes);
        rows = new SyncRows(dataSource);
        actors = SyncActors.create(users);
    }

    @AfterEach
    void tearDown() throws SQLException {
        rows.close();
        users.close();
    }

    /**
     * The late transaction writes first and takes the lower change_seq; the
     * early one, which started first, writes after it and commits. A cursor
     * on change_seq alone moves past the late row before it is visible.
     */
    @Test
    void aChangeThatCommitsAfterALaterNumberWasPulledIsNotSkipped() throws SQLException {
        String since = currentCursor(actors.staffToken());
        UUID lateSupplier = rows.newSupplier();
        UUID earlySupplier = rows.newSupplier();
        SyncPulls.Pulled whileOpen;
        SyncPulls.Pulled afterCommit;
        try (OpenTransaction early = OpenTransaction.begin(dataSource);
                OpenTransaction late = OpenTransaction.begin(dataSource)) {
            late.insertSupplier(lateSupplier);
            early.insertSupplier(earlySupplier);
            assertThat(late.changeSeq(lateSupplier)).as("the late row has the lower number")
                    .isLessThan(early.changeSeq(earlySupplier));
            early.commit();

            whileOpen = pullAll(actors.staffToken(), since);
            late.commit();
            afterCommit = pullAll(actors.staffToken(), whileOpen.cursor());
        }

        assertThat(keys(whileOpen.changes())).containsExactly("SUPPLIER:" + earlySupplier);
        assertThat(keys(afterCommit.changes())).containsExactly("SUPPLIER:" + lateSupplier);
    }

    /**
     * The open transaction started first: the page stops below it, so a
     * change committed after it started waits until it finishes, and both
     * come in one pull.
     */
    @Test
    void aPageStopsBelowTheOldestTransactionStillInProgress() throws SQLException {
        String since = currentCursor(actors.staffToken());
        UUID oldestSupplier = rows.newSupplier();
        UUID newerSupplier = rows.newSupplier();
        SyncPulls.Pulled whileOpen;
        SyncPulls.Pulled afterCommit;
        try (OpenTransaction oldest = OpenTransaction.begin(dataSource);
                OpenTransaction newer = OpenTransaction.begin(dataSource)) {
            oldest.insertSupplier(oldestSupplier);
            newer.insertSupplier(newerSupplier);
            newer.commit();

            whileOpen = pullAll(actors.staffToken(), since);
            oldest.commit();
            afterCommit = pullAll(actors.staffToken(), whileOpen.cursor());
        }

        assertThat(whileOpen.changes()).as("nothing past the open transaction").isEmpty();
        assertThat(whileOpen.cursor()).isEqualTo(since);
        assertThat(keys(afterCommit.changes()))
                .containsExactly("SUPPLIER:" + oldestSupplier, "SUPPLIER:" + newerSupplier);
    }

    /**
     * A transaction on its own connection, which has already taken its
     * transaction id. Closing it rolls back what was not committed.
     */
    private static final class OpenTransaction implements AutoCloseable {

        private final Connection connection;

        private OpenTransaction(Connection connection) {
            this.connection = connection;
        }

        static OpenTransaction begin(DataSource dataSource) throws SQLException {
            OpenTransaction transaction = new OpenTransaction(dataSource.getConnection());
            try {
                transaction.connection.setAutoCommit(false);
                try (PreparedStatement select = transaction.connection.prepareStatement("SELECT pg_current_xact_id()");
                        ResultSet ignored = select.executeQuery()) {
                    return transaction;
                }
            } catch (SQLException e) {
                transaction.close();
                throw e;
            }
        }

        void insertSupplier(UUID id) throws SQLException {
            try (PreparedStatement insert = connection.prepareStatement(INSERT_SUPPLIER)) {
                insert.setObject(1, id);
                insert.executeUpdate();
            }
        }

        long changeSeq(UUID id) throws SQLException {
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT change_seq FROM supplier WHERE id = ?")) {
                select.setObject(1, id);
                try (ResultSet row = select.executeQuery()) {
                    if (!row.next()) {
                        throw new AssertionError("no supplier " + id);
                    }
                    return row.getLong(1);
                }
            }
        }

        void commit() throws SQLException {
            connection.commit();
        }

        @Override
        public void close() throws SQLException {
            try {
                connection.rollback();
                connection.setAutoCommit(true);
            } finally {
                connection.close();
            }
        }
    }
}
