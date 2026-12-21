package dev.myvoucher.database;

import dev.myvoucher.repository.Repositories;
import dev.myvoucher.testsupport.TempDirectories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.CleanupMode;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.logging.Logger;

abstract class RepositoryTestBase {

    private static final Logger LOGGER = Logger.getLogger("myvoucher-repository-test");

    @TempDir(cleanup = CleanupMode.NEVER)
    Path tempDir;

    protected DatabaseManager database;
    protected Repositories repositories;

    @BeforeEach
    void openMigratedRepositoryDatabase() throws Exception {
        database = new DatabaseManager(tempDir.resolve("repositories.db"), 5000, LOGGER);
        database.open();
        MigrationManager.builtIn().migrate(database);
        repositories = SqliteRepositories.create(database);
    }

    @AfterEach
    void closeRepositoryDatabaseAndCleanDirectory() throws SQLException {
        try {
            if (database != null) {
                database.close();
            }
        } finally {
            TempDirectories.deleteRecursively(tempDir);
        }
    }
}
