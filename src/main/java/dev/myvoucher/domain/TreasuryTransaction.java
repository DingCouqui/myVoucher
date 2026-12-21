package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

/**
 * Durable evidence for one fee collection attempt. Fee records are separate from escrow rows.
 */
public record TreasuryTransaction(
        UUID treasuryTxnId,
        UUID issuanceTxnId,
        UUID issuerUuid,
        Money amount,
        TreasuryKind treasuryKind,
        String treasuryReference,
        TreasuryStatus status,
        String vaultEvidence,
        Instant createdAt,
        Instant updatedAt
) {

    public TreasuryTransaction {
        Objects.requireNonNull(treasuryTxnId, "treasuryTxnId");
        Objects.requireNonNull(issuanceTxnId, "issuanceTxnId");
        Objects.requireNonNull(issuerUuid, "issuerUuid");
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("treasury amount must be positive");
        }
        Objects.requireNonNull(treasuryKind, "treasuryKind");
        Objects.requireNonNull(treasuryReference, "treasuryReference");
        if (treasuryReference.isBlank()) {
            throw new IllegalArgumentException("treasuryReference must not be blank");
        }
        treasuryReference = treasuryReference.trim();
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
        createdAt = createdAt.truncatedTo(ChronoUnit.MILLIS);
        updatedAt = updatedAt.truncatedTo(ChronoUnit.MILLIS);
        if (updatedAt.isBefore(createdAt)) {
            throw new IllegalArgumentException("updatedAt must not be before createdAt");
        }
        vaultEvidence = blankToNull(vaultEvidence);
    }

    public static TreasuryTransaction pending(
            UUID treasuryTxnId,
            UUID issuanceTxnId,
            UUID issuerUuid,
            Money amount,
            TreasuryKind treasuryKind,
            String treasuryReference,
            Instant createdAt
    ) {
        return new TreasuryTransaction(
                treasuryTxnId, issuanceTxnId, issuerUuid, amount, treasuryKind, treasuryReference,
                TreasuryStatus.PENDING, null, createdAt, createdAt);
    }

    public TreasuryTransaction withStatus(TreasuryStatus newStatus, String newEvidence, Instant when) {
        Objects.requireNonNull(newStatus, "newStatus");
        Objects.requireNonNull(when, "when");
        return new TreasuryTransaction(
                treasuryTxnId, issuanceTxnId, issuerUuid, amount, treasuryKind, treasuryReference,
                newStatus, newEvidence, createdAt, when);
    }

    private static String blankToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
