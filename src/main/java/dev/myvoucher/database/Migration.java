package dev.myvoucher.database;

import java.util.List;
import java.util.Objects;

/**
 * One immutable, ordered database schema version. A published migration's version and statements
 * must never be edited; add a new version instead.
 */
public record Migration(int version, String description, List<String> statements) {

    public Migration {
        if (version <= 0) {
            throw new IllegalArgumentException("Migration version must be positive");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Migration description must not be blank");
        }
        Objects.requireNonNull(statements, "statements");
        if (statements.isEmpty()) {
            throw new IllegalArgumentException("Migration must contain at least one SQL statement");
        }
        List<String> checked = statements.stream()
                .map(statement -> {
                    if (statement == null || statement.isBlank()) {
                        throw new IllegalArgumentException("Migration statements must not be blank");
                    }
                    return statement;
                })
                .toList();
        statements = List.copyOf(checked);
    }
}
