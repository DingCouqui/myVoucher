package dev.myvoucher.database;

import dev.myvoucher.repository.PluginSettingsRepository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * SQLite implementation of persisted runtime settings.
 */
public final class SqlitePluginSettingsRepository extends SqliteRepositorySupport
        implements PluginSettingsRepository {

    public SqlitePluginSettingsRepository(DatabaseManager database) {
        super(database);
    }

    @Override
    public Optional<String> get(String key) throws SQLException {
        String normalizedKey = requireKey(key);
        return database.withConnection(connection -> {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT setting_value FROM plugin_settings WHERE setting_key = ?")) {
                query.setString(1, normalizedKey);
                try (ResultSet resultSet = query.executeQuery()) {
                    return resultSet.next()
                            ? Optional.of(resultSet.getString(1))
                            : Optional.empty();
                }
            }
        });
    }

    @Override
    public Map<String, String> findAll() throws SQLException {
        return database.withConnection(connection -> {
            Map<String, String> settings = new LinkedHashMap<>();
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT setting_key, setting_value FROM plugin_settings ORDER BY setting_key ASC");
                 ResultSet resultSet = query.executeQuery()) {
                while (resultSet.next()) {
                    settings.put(resultSet.getString(1), resultSet.getString(2));
                }
            }
            return Collections.unmodifiableMap(settings);
        });
    }

    @Override
    public void set(String key, String value, Instant updatedAt) throws SQLException {
        String normalizedKey = requireKey(key);
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(updatedAt, "updatedAt");
        database.withConnection(connection -> {
            try (PreparedStatement upsert = connection.prepareStatement("""
                    INSERT INTO plugin_settings (setting_key, setting_value, updated_at)
                    VALUES (?, ?, ?)
                    ON CONFLICT(setting_key) DO UPDATE SET
                        setting_value = excluded.setting_value,
                        updated_at = excluded.updated_at
                    """)) {
                upsert.setString(1, normalizedKey);
                upsert.setString(2, value);
                upsert.setLong(3, dbMillis(updatedAt));
                upsert.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public boolean delete(String key) throws SQLException {
        String normalizedKey = requireKey(key);
        return database.withConnection(connection -> {
            try (PreparedStatement delete = connection.prepareStatement(
                    "DELETE FROM plugin_settings WHERE setting_key = ?")) {
                delete.setString(1, normalizedKey);
                return delete.executeUpdate() == 1;
            }
        });
    }

    private static String requireKey(String key) {
        Objects.requireNonNull(key, "key");
        String normalized = key.trim();
        if (normalized.isEmpty()) {
            throw new IllegalArgumentException("setting key must not be blank");
        }
        return normalized;
    }
}
