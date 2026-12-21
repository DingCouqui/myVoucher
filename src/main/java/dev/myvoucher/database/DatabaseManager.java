package dev.myvoucher.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the SQLite connection pool and provides connection/transaction entry points.
 *
 * <p>All JDBC calls block. Callers must run them off the server main thread; this class only
 * manages the pool and never schedules work on its own. It does not create business tables yet.</p>
 */
public final class DatabaseManager implements AutoCloseable {

    private static final String POOL_NAME = "myVoucher-SQLite";

    private final Path databaseFile;
    private final int busyTimeoutMs;
    private final Logger logger;
    private volatile HikariDataSource dataSource;

    public DatabaseManager(Path databaseFile, int busyTimeoutMs, Logger logger) {
        this.databaseFile = Objects.requireNonNull(databaseFile, "databaseFile")
                .toAbsolutePath().normalize();
        if (busyTimeoutMs < 0) {
            throw new IllegalArgumentException("busyTimeoutMs must not be negative");
        }
        this.busyTimeoutMs = busyTimeoutMs;
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    /**
     * Creates the parent directory, opens the SQLite pool, and verifies a connection can be used.
     * Calling this more than once on an already-open manager is a no-op.
     */
    public synchronized void open() throws IOException, SQLException {
        if (isOpen()) {
            return;
        }

        Path parent = databaseFile.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        SQLiteConfig sqliteConfig = new SQLiteConfig();
        sqliteConfig.enforceForeignKeys(true);
        sqliteConfig.setJournalMode(SQLiteConfig.JournalMode.WAL);
        sqliteConfig.setSynchronous(SQLiteConfig.SynchronousMode.FULL);
        sqliteConfig.setBusyTimeout(busyTimeoutMs);

        SQLiteDataSource sqliteDataSource = new SQLiteDataSource(sqliteConfig);
        sqliteDataSource.setUrl("jdbc:sqlite:" + databaseFile.toString().replace('\\', '/'));

        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setDataSource(sqliteDataSource);
        hikariConfig.setPoolName(POOL_NAME);
        // SQLite permits one writer; a single pooled connection keeps local transactions
        // deterministic and avoids cross-connection SQLITE_BUSY races.
        hikariConfig.setMaximumPoolSize(1);
        hikariConfig.setMinimumIdle(1);
        hikariConfig.setAutoCommit(true);
        hikariConfig.setConnectionTimeout(15_000);
        hikariConfig.setValidationTimeout(5_000);
        hikariConfig.setConnectionTestQuery("SELECT 1");
        hikariConfig.setInitializationFailTimeout(0);

        HikariDataSource opened = new HikariDataSource(hikariConfig);
        try {
            // Force a connection check now instead of only on the first business operation.
            try (Connection connection = opened.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("SELECT 1");
            }
        } catch (SQLException | RuntimeException e) {
            opened.close();
            throw e;
        }
        this.dataSource = opened;
    }

    public boolean isOpen() {
        HikariDataSource current = dataSource;
        return current != null && !current.isClosed();
    }

    public Path databaseFile() {
        return databaseFile;
    }

    public int busyTimeoutMs() {
        return busyTimeoutMs;
    }

    /**
     * Borrows a connection with the pool's normal auto-commit behavior.
     */
    public <T> T withConnection(SqlFunction<T> work) throws SQLException {
        Objects.requireNonNull(work, "work");
        HikariDataSource current = requireOpen();
        try (Connection connection = current.getConnection()) {
            return work.apply(connection);
        }
    }

    /**
     * Runs work inside one SQLite transaction, commits on normal return, and rolls back on failure.
     * The connection's previous auto-commit setting is restored before it returns to the pool.
     */
    public <T> T inTransaction(SqlFunction<T> work) throws SQLException {
        Objects.requireNonNull(work, "work");
        HikariDataSource current = requireOpen();
        try (Connection connection = current.getConnection()) {
            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                T result = work.apply(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException | Error failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            } finally {
                try {
                    connection.setAutoCommit(previousAutoCommit);
                } catch (SQLException resetFailure) {
                    logger.log(Level.WARNING, "Failed to restore SQLite auto-commit state", resetFailure);
                }
            }
        }
    }

    private HikariDataSource requireOpen() throws SQLException {
        HikariDataSource current = dataSource;
        if (current == null || current.isClosed()) {
            throw new SQLException("SQLite database is not open");
        }
        return current;
    }

    @Override
    public synchronized void close() {
        HikariDataSource current = dataSource;
        dataSource = null;
        if (current != null && !current.isClosed()) {
            try (Connection connection = current.getConnection();
                 Statement statement = connection.createStatement()) {
                // Fold the WAL back into the main file on graceful shutdown so the data file
                // can be backed up or moved immediately after the pool closes.
                statement.execute("PRAGMA wal_checkpoint(TRUNCATE)");
            } catch (SQLException e) {
                logger.log(Level.WARNING, "SQLite WAL checkpoint failed during shutdown", e);
            }
            current.close();
        }
    }
}
