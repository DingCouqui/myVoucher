package dev.myvoucher.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Applies registered SQL migrations in ascending version order.
 *
 * <p>Each migration and its schema_version row commit in one SQLite transaction. Re-running
 * {@link #migrate(DatabaseManager)} is a no-op once the database is current. A database whose
 * recorded history is not a prefix of this build's migrations is rejected rather than guessed at.</p>
 */
public final class MigrationManager {

    private static final String CREATE_SCHEMA_VERSION_TABLE = """
            CREATE TABLE IF NOT EXISTS schema_version (
                version INTEGER PRIMARY KEY CHECK (version > 0),
                applied_at INTEGER NOT NULL
            )
            """;
    private static final String INSERT_SCHEMA_VERSION =
            "INSERT INTO schema_version (version, applied_at) VALUES (?, ?)";
    private static final String SELECT_VERSIONS =
            "SELECT version FROM schema_version ORDER BY version ASC";

    private final List<Migration> migrations;

    public MigrationManager(Collection<Migration> migrations) {
        Objects.requireNonNull(migrations, "migrations");
        List<Migration> sorted = new ArrayList<>(migrations);
        sorted.sort(Comparator.comparingInt(Migration::version));
        for (int i = 1; i < sorted.size(); i++) {
            if (sorted.get(i - 1).version() == sorted.get(i).version()) {
                throw new IllegalArgumentException(
                        "Duplicate migration version: " + sorted.get(i).version());
            }
        }
        this.migrations = List.copyOf(sorted);
    }

    public static MigrationManager builtIn() {
        return new MigrationManager(DatabaseMigrations.builtIn());
    }

    public List<Migration> migrations() {
        return migrations;
    }

    public int latestVersion() {
        return migrations.isEmpty() ? 0 : migrations.get(migrations.size() - 1).version();
    }

    /**
     * Applies every pending migration and returns how many were applied by this call.
     */
    public int migrate(DatabaseManager database) throws SQLException, MigrationException {
        Objects.requireNonNull(database, "database");
        ensureSchemaVersionTable(database);
        List<Integer> appliedVersions = readAppliedVersions(database);
        validateHistory(appliedVersions);

        int appliedCount = 0;
        for (int i = appliedVersions.size(); i < migrations.size(); i++) {
            applyMigration(database, migrations.get(i));
            appliedCount++;
        }
        return appliedCount;
    }

    public int currentVersion(DatabaseManager database) throws SQLException {
        Objects.requireNonNull(database, "database");
        ensureSchemaVersionTable(database);
        List<Integer> appliedVersions = readAppliedVersions(database);
        return appliedVersions.isEmpty() ? 0 : appliedVersions.get(appliedVersions.size() - 1);
    }

    private static void ensureSchemaVersionTable(DatabaseManager database) throws SQLException {
        database.inTransaction(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute(CREATE_SCHEMA_VERSION_TABLE);
            }
            return null;
        });
    }

    private static List<Integer> readAppliedVersions(DatabaseManager database) throws SQLException {
        return database.withConnection(connection -> {
            List<Integer> versions = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(SELECT_VERSIONS)) {
                while (resultSet.next()) {
                    versions.add(resultSet.getInt(1));
                }
            }
            return List.copyOf(versions);
        });
    }

    private void validateHistory(List<Integer> appliedVersions) throws MigrationException {
        if (appliedVersions.size() > migrations.size()) {
            throw new MigrationException(
                    "Database schema history has " + appliedVersions.size()
                            + " migrations but this build only knows " + migrations.size());
        }
        for (int i = 0; i < appliedVersions.size(); i++) {
            int expected = migrations.get(i).version();
            int actual = appliedVersions.get(i);
            if (actual != expected) {
                throw new MigrationException(
                        "Database schema history mismatch at position " + (i + 1)
                                + ": expected version " + expected + " but found " + actual);
            }
        }
    }

    private static void applyMigration(DatabaseManager database, Migration migration)
            throws MigrationException {
        try {
            database.inTransaction(connection -> {
                executeStatements(connection, migration);
                recordVersion(connection, migration.version());
                return null;
            });
        } catch (SQLException | RuntimeException e) {
            throw new MigrationException(
                    "Failed to apply migration V" + migration.version() + " ("
                            + migration.description() + "): " + e.getMessage(),
                    e);
        }
    }

    private static void executeStatements(Connection connection, Migration migration)
            throws SQLException {
        try (Statement statement = connection.createStatement()) {
            for (String sql : migration.statements()) {
                statement.execute(sql);
            }
        }
    }

    private static void recordVersion(Connection connection, int version) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(INSERT_SCHEMA_VERSION)) {
            insert.setInt(1, version);
            insert.setLong(2, System.currentTimeMillis());
            insert.executeUpdate();
        }
    }
}
