package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Reward-delivery obligation for one successful redemption.
 */
public record RedemptionClaim(
        UUID redemptionId,
        UUID batchId,
        UUID redeemerUuid,
        Status status,
        Instant createdAt,
        Instant deliveredAt
) {

    public enum Status {
        OPEN,
        DELIVERED,
        CLOSED
    }

    public RedemptionClaim {
        Objects.requireNonNull(redemptionId, "redemptionId");
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(redeemerUuid, "redeemerUuid");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        createdAt = createdAt.truncatedTo(ChronoUnit.MILLIS);
        if (deliveredAt != null) {
            deliveredAt = deliveredAt.truncatedTo(ChronoUnit.MILLIS);
            if (deliveredAt.isBefore(createdAt)) {
                throw new IllegalArgumentException("deliveredAt must not be before createdAt");
            }
        }
        if (status == Status.DELIVERED && deliveredAt == null) {
            throw new IllegalArgumentException("DELIVERED claim requires deliveredAt");
        }
        if (status != Status.DELIVERED && deliveredAt != null) {
            throw new IllegalArgumentException("only DELIVERED claim may have deliveredAt");
        }
    }

    public static RedemptionClaim open(UUID redemptionId, UUID batchId, UUID redeemerUuid, Instant createdAt) {
        return new RedemptionClaim(
                redemptionId, batchId, redeemerUuid, Status.OPEN, createdAt, null);
    }

    public RedemptionClaim markDelivered(Instant when) {
        Objects.requireNonNull(when, "when");
        if (status != Status.OPEN) {
            throw new IllegalStateException("only an OPEN claim can be delivered");
        }
        return new RedemptionClaim(redemptionId, batchId, redeemerUuid, Status.DELIVERED, createdAt, when);
    }

    public RedemptionClaim close() {
        if (status != Status.OPEN) {
            throw new IllegalStateException("only an OPEN claim can be closed");
        }
        return new RedemptionClaim(redemptionId, batchId, redeemerUuid, Status.CLOSED, createdAt, null);
    }
}
