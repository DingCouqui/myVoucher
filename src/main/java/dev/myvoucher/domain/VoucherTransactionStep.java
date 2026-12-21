package dev.myvoucher.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;

/**
 * One write-ahead step and its optional evidence snapshot. Evidence bytes are opaque to the domain.
 */
public record VoucherTransactionStep(
        UUID txnId,
        int stepNo,
        String stepName,
        StepStatus status,
        byte[] evidence,
        Instant updatedAt
) {

    public VoucherTransactionStep {
        Objects.requireNonNull(txnId, "txnId");
        if (stepNo < 0) {
            throw new IllegalArgumentException("stepNo must not be negative");
        }
        Objects.requireNonNull(stepName, "stepName");
        if (stepName.isBlank()) {
            throw new IllegalArgumentException("stepName must not be blank");
        }
        stepName = stepName.trim();
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(updatedAt, "updatedAt");
        evidence = evidence == null ? null : evidence.clone();
        updatedAt = updatedAt.truncatedTo(ChronoUnit.MILLIS);
    }

    @Override
    public byte[] evidence() {
        return evidence == null ? null : evidence.clone();
    }

    public VoucherTransactionStep withStatus(StepStatus newStatus, byte[] newEvidence, Instant when) {
        Objects.requireNonNull(newStatus, "newStatus");
        Objects.requireNonNull(when, "when");
        return new VoucherTransactionStep(txnId, stepNo, stepName, newStatus, newEvidence, when);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof VoucherTransactionStep that)) {
            return false;
        }
        return stepNo == that.stepNo
                && txnId.equals(that.txnId)
                && stepName.equals(that.stepName)
                && status == that.status
                && Arrays.equals(evidence, that.evidence)
                && updatedAt.equals(that.updatedAt);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(txnId, stepNo, stepName, status, updatedAt);
        return 31 * result + Arrays.hashCode(evidence);
    }
}
