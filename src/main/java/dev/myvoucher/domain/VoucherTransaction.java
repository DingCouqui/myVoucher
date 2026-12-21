package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Operation-log head for one durable voucher operation.
 */
public record VoucherTransaction(
        UUID txnId,
        VoucherTransactionType type,
        VoucherTransactionState state,
        UUID batchId,
        UUID actorUuid,
        boolean manualRetryUsed,
        Instant createdAt,
        Instant updatedAt,
        String errorCode
) {

    public VoucherTransaction {
        Objects.requireNonNull(txnId, "txnId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        createdAt = createdAt.truncatedTo(ChronoUnit.MILLIS);
        updatedAt = updatedAt.truncatedTo(ChronoUnit.MILLIS);
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }
        errorCode = blankToNull(errorCode);
    }

    public static VoucherTransaction create(
            UUID txnId,
            VoucherTransactionType type,
            UUID batchId,
            UUID actorUuid,
            Instant createdAt
    ) {
        return new VoucherTransaction(
                txnId, type, VoucherTransactionState.CREATED, batchId, actorUuid,
                false, createdAt, createdAt, null);
    }

    public VoucherTransaction withState(VoucherTransactionState newState, Instant when, String newErrorCode) {
        Objects.requireNonNull(newState, "newState");
        Objects.requireNonNull(when, "when");
        return new VoucherTransaction(
                txnId, type, newState, batchId, actorUuid, manualRetryUsed,
                createdAt, when, newErrorCode);
    }

    public VoucherTransaction withManualRetryUsed(Instant when) {
        Objects.requireNonNull(when, "when");
        return new VoucherTransaction(
                txnId, type, state, batchId, actorUuid, true,
                createdAt, when, errorCode);
    }

    public boolean isTerminal() {
        return state == VoucherTransactionState.COMPLETED || state == VoucherTransactionState.FAILED;
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
