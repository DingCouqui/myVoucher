package dev.myvoucher.database;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * JDBC work that returns a value and runs with a connection supplied by {@link DatabaseManager}.
 */
@FunctionalInterface
public interface SqlFunction<T> {
    T apply(Connection connection) throws SQLException;
}
