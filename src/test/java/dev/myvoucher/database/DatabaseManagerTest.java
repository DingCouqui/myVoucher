package dev.myvoucher.database;

import dev.myvoucher.testsupport.TempDirectories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseManagerTest {

    private static final Logger LOGGER = Logger.getLogger("myvoucher-database-test");

    @TempDir(cleanup = CleanupMode.NEVER)
    Path tempDir;

    @AfterEach
    void cleanUpTempDirectory() {
        TempDirectories.deleteRecursively(tempDir);
    }

    @Test
    void opensNestedDatabaseFileAndConfiguresSqlitePragmas() throws Exception {
        Path file = tempDir.resolve("nested").resolve("data").resolve("myvoucher.db");

        try (DatabaseManager database = new DatabaseManager(file, 5000, LOGGER)) {
            assertFalse(database.isOpen());
            database.open();
            database.open(); // idempotent while open

            assertTrue(database.isOpen());
            assertTrue(Files.isRegularFile(file));
            assertEquals(file.toAbsolutePath().normalize(), database.databaseFile());
            assertEquals(5000, database.busyTimeoutMs());

            database.withConnection(connection -> {
                assertEquals("wal", queryString(connection, "PRAGMA journal_mode").toLowerCase());
                assertEquals(1, queryInt(connection, "PRAGMA foreign_keys"));
                assertEquals(5000, queryInt(connection, "PRAGMA busy_timeout"));
                assertEquals(2, queryInt(connection, "PRAGMA synchronous")); // FULL
                assertTrue(connection.getAutoCommit());
                return null;
            });
        }

        // A closed Windows handle would prevent this delete.
        assertTrue(Files.deleteIfExists(file));
    }

    @Test
    void commitsCompletedTransactionAndRollsBackFailedOne() throws Exception {
        Path file = tempDir.resolve("transactions.db");
        try (DatabaseManager database = new DatabaseManager(file, 2000, LOGGER)) {
            database.open();
            database.inTransaction(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("CREATE TABLE sample (id INTEGER PRIMARY KEY, label TEXT NOT NULL)");
                }
                return null;
            });

            database.inTransaction(connection -> {
                try (var insert = connection.prepareStatement("INSERT INTO sample (label) VALUES (?)")) {
                    insert.setString(1, "committed");
                    insert.executeUpdate();
                }
                return null;
            });
            assertEquals(1, countRows(database));

            assertThrows(SQLException.class, () -> database.inTransaction(connection -> {
                try (var insert = connection.prepareStatement("INSERT INTO sample (label) VALUES (?)")) {
                    insert.setString(1, "rolled-back");
                    insert.executeUpdate();
                }
                throw new SQLException("intentional rollback");
            }));
            assertEquals(1, countRows(database));

            database.inTransaction(connection -> {
                try (Statement statement = connection.createStatement()) {
                    statement.executeUpdate("INSERT INTO sample (label) VALUES ('second-commit')");
                }
                return null;
            });
            assertEquals(2, countRows(database));
        }
    }

    @Test
    void closeIsIdempotentAndClosedManagerRejectsFurtherWork() throws Exception {
        DatabaseManager database = new DatabaseManager(tempDir.resolve("closed.db"), 0, LOGGER);
        database.open();
        assertTrue(database.isOpen());

        database.close();
        database.close();

        assertFalse(database.isOpen());
        assertThrows(SQLException.class, () -> database.withConnection(connection -> null));
        assertThrows(SQLException.class, () -> database.inTransaction(connection -> null));
    }

    private static long countRows(DatabaseManager database) throws SQLException {
        return database.withConnection(connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM sample")) {
                assertTrue(resultSet.next());
                return resultSet.getLong(1);
            }
        });
    }

    private static int queryInt(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertTrue(resultSet.next());
            return resultSet.getInt(1);
        }
    }

    private static String queryString(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(sql)) {
            assertTrue(resultSet.next());
            return resultSet.getString(1);
        }
    }
}
