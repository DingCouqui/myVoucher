package dev.myvoucher.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

/**
 * The built-in, ordered migrations packaged with myVoucher.
 */
public final class DatabaseMigrations {

    private static final String INITIAL_SCHEMA_RESOURCE = "db/migration/V001__initial_schema.sql";

    private DatabaseMigrations() {
    }

    public static List<Migration> builtIn() {
        return List.of(loadMigration(
                1,
                "initial voucher, escrow, claim, treasury and audit schema",
                INITIAL_SCHEMA_RESOURCE));
    }

    static Migration loadMigration(int version, String description, String resourcePath) {
        Objects.requireNonNull(resourcePath, "resourcePath");
        try (InputStream input = DatabaseMigrations.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IllegalStateException("Missing packaged migration resource: " + resourcePath);
            }
            String script = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            return new Migration(version, description, SqlScriptSplitter.split(script));
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read packaged migration resource: " + resourcePath, e);
        }
    }
}
