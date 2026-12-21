package dev.myvoucher.database;

import dev.myvoucher.testsupport.TempDirectories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MigrationManagerTest {

    private static final Logger LOGGER = Logger.getLogger("myvoucher-migration-test");

    @TempDir(cleanup = CleanupMode.NEVER)
    Path tempDir;

    @AfterEach
    void cleanUpTempDirectory() {
        TempDirectories.deleteRecursively(tempDir);
    }

    @Test
    void builtInMigrationCreatesFullSchemaAndIsIdempotent() throws Exception {
        try (DatabaseManager database = new DatabaseManager(tempDir.resolve("schema.db"), 5000, LOGGER)) {
            database.open();
            MigrationManager manager = MigrationManager.builtIn();

            assertEquals(0, manager.currentVersion(database));
            assertEquals(1, manager.migrate(database));
            assertEquals(1, manager.currentVersion(database));
            assertEquals(0, manager.migrate(database)); // repeated start applies nothing

            List<String> tables = queryStrings(database,
                    "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' ORDER BY name");
            assertTrue(tables.containsAll(List.of(
                    "schema_version",
                    "voucher_batches",
                    "voucher_rewards",
                    "voucher_transactions",
                    "voucher_transaction_steps",
                    "redemption_claims",
                    "expiry_refund_claims",
                    "escrow_items",
                    "escrow_currency",
                    "treasury_transactions",
                    "voucher_transfer_logs",
                    "audit_events",
                    "plugin_settings"
            )), "missing tables in initial schema: " + tables);
            assertEquals(List.of("1"), queryStrings(database,
                    "SELECT CAST(version AS TEXT) FROM schema_version ORDER BY version"));
            assertTrue(queryLong(database, "SELECT applied_at FROM schema_version WHERE version = 1") > 0);
        }
    }

    @Test
    void initialSchemaEnforcesCoreBatchConstraints() throws Exception {
        try (DatabaseManager database = new DatabaseManager(tempDir.resolve("constraints.db"), 5000, LOGGER)) {
            database.open();
            MigrationManager.builtIn().migrate(database);

            database.inTransaction(connection -> {
                try (PreparedStatement insert = connection.prepareStatement("""
                        INSERT INTO voucher_batches (
                            batch_id, issuance_txn_id, issuer_uuid, mode, bound_uuid,
                            total_quantity, redeemed_quantity, remaining_quantity,
                            status, currency_scale, created_at, expires_at
                        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """)) {
                    insert.setString(1, "batch-ok");
                    insert.setString(2, "issue-ok");
                    insert.setString(3, "issuer");
                    insert.setString(4, "FREE");
                    insert.setString(5, null);
                    insert.setInt(6, 10);
                    insert.setInt(7, 2);
                    insert.setInt(8, 8);
                    insert.setString(9, "ACTIVE");
                    insert.setInt(10, 2);
                    insert.setLong(11, 1000);
                    insert.setLong(12, 2000);
                    insert.executeUpdate();
                }
                return null;
            });

            assertThrows(SQLException.class, () -> database.inTransaction(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("""
                            UPDATE voucher_batches
                            SET remaining_quantity = 9
                            WHERE batch_id = 'batch-ok'
                            """);
                }
                return null;
            }));
            assertThrows(SQLException.class, () -> database.inTransaction(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("""
                            INSERT INTO voucher_batches VALUES (
                                'batch-bad', 'issue-bad', 'issuer', 'BOUND', NULL,
                                1, 0, 1, 'ACTIVE', 2, 1000, NULL
                            )
                            """);
                }
                return null;
            }));
            assertEquals(1, queryLong(database, "SELECT COUNT(*) FROM voucher_batches"));
            assertEquals(8, queryLong(database,
                    "SELECT remaining_quantity FROM voucher_batches WHERE batch_id = 'batch-ok'"));
        }
    }

    @Test
    void upgradeKeepsExistingRows() throws Exception {
        Migration versionOne = new Migration(1, "create sample", List.of(
                "CREATE TABLE sample (id INTEGER PRIMARY KEY, label TEXT NOT NULL)"));
        Migration versionTwo = new Migration(2, "add note and extra table", List.of(
                "ALTER TABLE sample ADD COLUMN note TEXT",
                "CREATE TABLE extra (id INTEGER PRIMARY KEY)"));

        try (DatabaseManager database = new DatabaseManager(tempDir.resolve("upgrade.db"), 5000, LOGGER)) {
            database.open();
            assertEquals(1, new MigrationManager(List.of(versionOne)).migrate(database));
            database.inTransaction(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("INSERT INTO sample (id, label) VALUES (1, 'kept')");
                }
                return null;
            });

            MigrationManager upgraded = new MigrationManager(List.of(versionTwo, versionOne));
            assertEquals(List.of(1, 2), upgraded.migrations().stream().map(Migration::version).toList());
            assertEquals(1, upgraded.migrate(database));
            assertEquals(2, upgraded.currentVersion(database));
            assertFalse(upgraded.migrate(database) > 0);

            database.withConnection(connection -> {
                try (Statement statement = connection.createStatement();
                     ResultSet resultSet = statement.executeQuery("SELECT label, note FROM sample WHERE id = 1")) {
                    assertTrue(resultSet.next());
                    assertEquals("kept", resultSet.getString(1));
                    assertNull(resultSet.getString(2));
                }
                return null;
            });
        }
    }

    @Test
    void failedMigrationRollsBackItsSchemaAndVersionRow() throws Exception {
        Migration good = new Migration(1, "create stable table", List.of(
                "CREATE TABLE stable (id INTEGER PRIMARY KEY)"));
        Migration broken = new Migration(2, "partially apply then fail", List.of(
                "CREATE TABLE half_done (id INTEGER PRIMARY KEY)",
                "INSERT INTO table_that_does_not_exist VALUES (1)"));

        try (DatabaseManager database = new DatabaseManager(tempDir.resolve("broken.db"), 5000, LOGGER)) {
            database.open();
            MigrationManager manager = new MigrationManager(List.of(good, broken));
            assertEquals(1, new MigrationManager(List.of(good)).migrate(database));

            MigrationException error = assertThrows(MigrationException.class, () -> manager.migrate(database));
            assertTrue(error.getMessage().contains("V2"));
            assertEquals(1, manager.currentVersion(database));
            assertEquals(List.of("1"), queryStrings(database,
                    "SELECT CAST(version AS TEXT) FROM schema_version ORDER BY version"));
            assertFalse(tableExists(database, "half_done"));
            assertTrue(tableExists(database, "stable"));
        }
    }

    @Test
    void rejectsDatabaseHistoryThatIsNotAPrefixOfKnownMigrations() throws Exception {
        Migration versionOne = new Migration(1, "one", List.of("CREATE TABLE one (id INTEGER PRIMARY KEY)"));
        Migration versionTwo = new Migration(2, "two", List.of("CREATE TABLE two (id INTEGER PRIMARY KEY)"));

        try (DatabaseManager database = new DatabaseManager(tempDir.resolve("future.db"), 5000, LOGGER)) {
            database.open();
            new MigrationManager(List.of(versionOne, versionTwo)).migrate(database);

            MigrationException error = assertThrows(MigrationException.class,
                    () -> new MigrationManager(List.of(versionOne)).migrate(database));
            assertTrue(error.getMessage().contains("schema history"));
            assertEquals(2, new MigrationManager(List.of(versionOne, versionTwo)).currentVersion(database));
        }
        assertThrows(IllegalArgumentException.class,
                () -> new MigrationManager(List.of(versionOne, versionOne)));
    }

    private static boolean tableExists(DatabaseManager database, String table) throws SQLException {
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?")) {
                query.setString(1, table);
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next();
                }
            }
        });
    }

    private static List<String> queryStrings(DatabaseManager database, String sql) throws SQLException {
        return database.withConnection(connection -> {
            List<String> values = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(sql)) {
                while (resultSet.next()) {
                    values.add(resultSet.getString(1));
                }
            }
            return List.copyOf(values);
        });
    }

    private static long queryLong(DatabaseManager database, String sql) throws SQLException {
        return database.withConnection(connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(sql)) {
                assertTrue(resultSet.next());
                return resultSet.getLong(1);
            }
        });
    }
}
