package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * The issuer's claim to the unredeemed escrow after a batch has expired.
 */
public record ExpiryRefundClaim(
        UUID batchId,
        UUID issuerUuid,
        int remainingQuantitySnapshot,
        Status status,
        Instant createdAt,
        Instant closedAt
) {

    public enum Status {
        OPEN,
        DELIVERED
    }

    public ExpiryRefundClaim {
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(issuerUuid, "issuerUuid");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if (remainingQuantitySnapshot <= 0) {
            throw new IllegalArgumentException("remainingQuantitySnapshot must be positive");
        }
        createdAt = createdAt.truncatedTo(ChronoUnit.MILLIS);
        if (closedAt != null) {
            closedAt = closedAt.truncatedTo(ChronoUnit.MILLIS);
            if (closedAt.isBefore(createdAt)) {
                throw new IllegalArgumentException("closedAt must not be before createdAt");
            }
        }
        if (status == Status.DELIVERED && closedAt == null) {
            throw new IllegalArgumentException("DELIVERED refund claim requires closedAt");
        }
        if (status == Status.OPEN && closedAt != null) {
            throw new IllegalArgumentException("OPEN refund claim must not have closedAt");
        }
    }

    public static ExpiryRefundClaim open(
            UUID batchId, UUID issuerUuid, int remainingQuantitySnapshot, Instant createdAt) {
        return new ExpiryRefundClaim(
                batchId, issuerUuid, remainingQuantitySnapshot, Status.OPEN, createdAt, null);
    }

    public ExpiryRefundClaim markDelivered(Instant when) {
        Objects.requireNonNull(when, "when");
        if (status != Status.OPEN) {
            throw new IllegalStateException("only an OPEN refund claim can be delivered");
        }
        return new ExpiryRefundClaim(
                batchId, issuerUuid, remainingQuantitySnapshot, Status.DELIVERED, createdAt, when);
    }
}
