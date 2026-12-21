package dev.myvoucher.database;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Small JDBC value-mapping helpers shared by SQLite repositories.
 */
abstract class SqliteRepositorySupport {

    protected final DatabaseManager database;

    protected SqliteRepositorySupport(DatabaseManager database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    protected static String dbUuid(UUID uuid) {
        return uuid == null ? null : uuid.toString();
    }

    protected static UUID readUuid(String value) throws SQLException {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new SQLException("Invalid UUID in database: " + value, e);
        }
    }

    protected static long dbMillis(Instant instant) {
        return Objects.requireNonNull(instant, "instant").toEpochMilli();
    }

    protected static Instant readInstant(long epochMillis) {
        return Instant.ofEpochMilli(epochMillis);
    }

    protected static void setNullableText(PreparedStatement statement, int index, String value)
            throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.VARCHAR);
        } else {
            statement.setString(index, value);
        }
    }

    protected static void setNullableLong(PreparedStatement statement, int index, Long value)
            throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.BIGINT);
        } else {
            statement.setLong(index, value);
        }
    }

    protected static void setNullableLong(PreparedStatement statement, int index, long value, boolean present)
            throws SQLException {
        if (present) {
            statement.setLong(index, value);
        } else {
            statement.setNull(index, Types.BIGINT);
        }
    }

    protected static Long readNullableLong(ResultSet resultSet, String column) throws SQLException {
        long value = resultSet.getLong(column);
        return resultSet.wasNull() ? null : value;
    }

    protected static Integer readNullableInt(ResultSet resultSet, String column) throws SQLException {
        int value = resultSet.getInt(column);
        return resultSet.wasNull() ? null : value;
    }
}
