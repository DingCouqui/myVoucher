package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Append-only audit record. A zero eventId denotes a new record awaiting database assignment.
 */
public record AuditEvent(
        long eventId,
        Instant occurredAt,
        UUID actorUuid,
        String action,
        UUID targetTxnId,
        UUID targetBatchId,
        String reason,
        String resultSummary
) {

    public AuditEvent {
        if (eventId < 0) {
            throw new IllegalArgumentException("eventId must not be negative");
        }
        Objects.requireNonNull(occurredAt, "occurredAt");
        occurredAt = occurredAt.truncatedTo(ChronoUnit.MILLIS);
        Objects.requireNonNull(action, "action");
        if (action.isBlank()) {
            throw new IllegalArgumentException("action must not be blank");
        }
        action = action.trim();
        reason = blankToNull(reason);
        resultSummary = blankToNull(resultSummary);
    }

    public static AuditEvent draft(
            Instant occurredAt,
            UUID actorUuid,
            String action,
            UUID targetTxnId,
            UUID targetBatchId,
            String reason,
            String resultSummary
    ) {
        return new AuditEvent(
                0, occurredAt, actorUuid, action, targetTxnId, targetBatchId, reason, resultSummary);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
