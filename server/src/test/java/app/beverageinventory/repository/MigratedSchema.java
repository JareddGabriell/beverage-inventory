package app.beverageinventory.repository;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;

/**
 * A schema of its own, migrated step by step, for the tests of a migration on
 * a database that already has data. It is dropped on {@link #close()}.
 */
final class MigratedSchema implements AutoCloseable {

    private final Flyway flyway;
    private final Connection connection;
    private final String name;

    private MigratedSchema(Flyway flyway, Connection connection, String name) {
        this.flyway = flyway;
        this.connection = connection;
        this.name = name;
    }

    /** An empty schema of this name, migrated to the version, which the statements then use. */
    static MigratedSchema at(String version, String name, Flyway flyway, DataSource dataSource) throws SQLException {
        MigratedSchema schema = new MigratedSchema(flyway, dataSource.getConnection(), name);
        schema.execute("DROP SCHEMA IF EXISTS " + name + " CASCADE");
        schema.migrateTo(version);
        schema.execute("SET search_path TO " + name);
        return schema;
    }

    void migrateTo(String version) {
        Flyway.configure().configuration(flyway.getConfiguration()).schemas(name).defaultSchema(name)
                .target(version).load().migrate();
    }

    void execute(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** Each row as its values joined by a bar. */
    List<String> rows(String sql) throws SQLException {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            List<String> rows = new ArrayList<>();
            while (result.next()) {
                List<String> values = new ArrayList<>();
                for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) {
                    values.add(String.valueOf(result.getString(i)));
                }
                rows.add(String.join("|", values));
            }
            return rows;
        }
    }

    @Override
    public void close() throws SQLException {
        try {
            execute("SET search_path TO DEFAULT");
            execute("DROP SCHEMA IF EXISTS " + name + " CASCADE");
        } finally {
            connection.close();
        }
    }
}
