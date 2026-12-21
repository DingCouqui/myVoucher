package dev.myvoucher.repository;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

/**
 * Persistence boundary for runtime settings changed by administrators.
 */
public interface PluginSettingsRepository {

    Optional<String> get(String key) throws SQLException;

    Map<String, String> findAll() throws SQLException;

    void set(String key, String value, Instant updatedAt) throws SQLException;

    boolean delete(String key) throws SQLException;
}
