package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Best-effort FREE-transfer audit aid. This is not a quota or ownership ledger.
 */
public record VoucherTransferLog(
        long logId,
        Instant occurredAt,
        UUID batchId,
        UUID senderUuid,
        UUID receiverUuid,
        int quantity
) {

    public VoucherTransferLog {
        if (logId < 0) {
            throw new IllegalArgumentException("logId must not be negative");
        }
        Objects.requireNonNull(occurredAt, "occurredAt");
        occurredAt = occurredAt.truncatedTo(ChronoUnit.MILLIS);
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(senderUuid, "senderUuid");
        Objects.requireNonNull(receiverUuid, "receiverUuid");
        if (quantity <= 0) {
            throw new IllegalArgumentException("transfer quantity must be positive");
        }
    }

    public static VoucherTransferLog draft(
            Instant occurredAt,
            UUID batchId,
            UUID senderUuid,
            UUID receiverUuid,
            int quantity
    ) {
        return new VoucherTransferLog(0, occurredAt, batchId, senderUuid, receiverUuid, quantity);
    }
}
