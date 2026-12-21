package dev.myvoucher.domain;

public enum VoucherTransactionState {
    CREATED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    RECOVERY_REQUIRED
}
