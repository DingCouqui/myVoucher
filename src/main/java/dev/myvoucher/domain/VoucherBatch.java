package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable snapshot of a voucher batch aggregate and its confirmed invariants.
 *
 * <p>Transition helpers are pure domain operations for validation and tests. Durable quota
 * changes still use the conditional SQL update in ARCHITECTURE.md; services must not implement a
 * read-modify-write against persisted state.</p>
 */
public record VoucherBatch(
        UUID batchId,
        UUID issuanceTxnId,
        UUID issuerUuid,
        VoucherMode mode,
        UUID boundUuid,
        RewardBundle rewardBundle,
        int totalQuantity,
        int redeemedQuantity,
        int remainingQuantity,
        BatchStatus status,
        int currencyScale,
        Instant createdAt,
        Instant expiresAt
) {

    public VoucherBatch {
        Objects.requireNonNull(batchId, "batchId");
        Objects.requireNonNull(issuanceTxnId, "issuanceTxnId");
        Objects.requireNonNull(issuerUuid, "issuerUuid");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(rewardBundle, "rewardBundle");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if (currencyScale < 0 || currencyScale > Money.MAX_SCALE) {
            throw new IllegalArgumentException("currencyScale out of range: " + currencyScale);
        }
        if (totalQuantity <= 0) {
            throw new IllegalArgumentException("totalQuantity must be positive");
        }
        if (redeemedQuantity < 0 || remainingQuantity < 0) {
            throw new IllegalArgumentException("quantities must not be negative");
        }
        if ((long) redeemedQuantity + remainingQuantity != totalQuantity) {
            throw new IllegalArgumentException(
                    "redeemedQuantity + remainingQuantity must equal totalQuantity");
        }
        if (mode == VoucherMode.BOUND && boundUuid == null) {
            throw new IllegalArgumentException("BOUND batch requires a bound redeemer");
        }
        if (mode == VoucherMode.FREE && boundUuid != null) {
            throw new IllegalArgumentException("FREE batch must not have a bound redeemer");
        }
        rewardBundle.currencyTotal().ifPresent(total -> {
            if (total.scale() != currencyScale) {
                throw new IllegalArgumentException(
                        "reward currency scale " + total.scale()
                                + " does not match batch currencyScale " + currencyScale);
            }
        });

        createdAt = createdAt.truncatedTo(ChronoUnit.MILLIS);
        if (expiresAt != null) {
            expiresAt = expiresAt.truncatedTo(ChronoUnit.MILLIS);
            if (!expiresAt.isAfter(createdAt)) {
                throw new IllegalArgumentException("expiresAt must be after createdAt");
            }
        }
    }

    /**
     * Creates a newly issued ACTIVE batch with the full quantity remaining.
     */
    public static VoucherBatch issue(
            UUID batchId,
            UUID issuanceTxnId,
            UUID issuerUuid,
            VoucherMode mode,
            UUID boundUuid,
            RewardBundle rewardBundle,
            int totalQuantity,
            int currencyScale,
            Instant createdAt,
            Instant expiresAt
    ) {
        return new VoucherBatch(
                batchId,
                issuanceTxnId,
                issuerUuid,
                mode,
                boundUuid,
                rewardBundle,
                totalQuantity,
                0,
                totalQuantity,
                BatchStatus.ACTIVE,
                currencyScale,
                createdAt,
                expiresAt
        );
    }

    public boolean isExpiredAt(Instant now) {
        Objects.requireNonNull(now, "now");
        if (status == BatchStatus.EXPIRED) {
            return true;
        }
        return expiresAt != null && !now.isBefore(expiresAt);
    }

    public boolean canRedeem(UUID redeemer, Instant now) {
        Objects.requireNonNull(redeemer, "redeemer");
        if (status != BatchStatus.ACTIVE || remainingQuantity <= 0 || isExpiredAt(now)) {
            return false;
        }
        return mode == VoucherMode.FREE || Objects.equals(boundUuid, redeemer);
    }

    /**
     * Returns a batch snapshot with one more successful redemption. Persisting this change is the
     * responsibility of the conditional quota update, not an in-memory update of stored state.
     */
    public VoucherBatch redeemOne(UUID redeemer, Instant now) {
        if (!canRedeem(redeemer, now)) {
            throw new IllegalStateException("batch cannot be redeemed by this player now");
        }
        return new VoucherBatch(
                batchId,
                issuanceTxnId,
                issuerUuid,
                mode,
                boundUuid,
                rewardBundle,
                totalQuantity,
                Math.addExact(redeemedQuantity, 1),
                remainingQuantity - 1,
                status,
                currencyScale,
                createdAt,
                expiresAt
        );
    }

    /**
     * Moves an ACTIVE batch to EXPIRED when its fixed expiry instant has been reached or passed.
     * Counts never change on expiry.
     */
    public VoucherBatch expireIfDue(Instant now) {
        Objects.requireNonNull(now, "now");
        if (status == BatchStatus.EXPIRED) {
            return this;
        }
        if (expiresAt == null || now.isBefore(expiresAt)) {
            throw new IllegalStateException("batch is not due to expire");
        }
        return new VoucherBatch(
                batchId,
                issuanceTxnId,
                issuerUuid,
                mode,
                boundUuid,
                rewardBundle,
                totalQuantity,
                redeemedQuantity,
                remainingQuantity,
                BatchStatus.EXPIRED,
                currencyScale,
                createdAt,
                expiresAt
        );
    }
}
