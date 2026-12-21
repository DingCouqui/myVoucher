package dev.myvoucher.database;

/**
 * Indicates that a database migration could not be applied or the recorded schema history is invalid.
 */
public final class MigrationException extends Exception {

    private static final long serialVersionUID = 1L;

    public MigrationException(String message) {
        super(message);
    }

    public MigrationException(String message, Throwable cause) {
        super(message, cause);
    }
}
