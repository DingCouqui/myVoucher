package dev.myvoucher.repository;

import java.util.Objects;

/**
 * The repository interfaces available to services after startup migrations complete.
 */
public record Repositories(
        VoucherRepository vouchers,
        VoucherTransactionRepository transactions,
        RedemptionClaimRepository redemptionClaims,
        ExpiryRefundClaimRepository expiryRefundClaims,
        EscrowRepository escrow,
        TreasuryTransactionRepository treasuryTransactions,
        AuditEventRepository auditEvents,
        VoucherTransferLogRepository transferLogs,
        PluginSettingsRepository settings
) {

    public Repositories {
        Objects.requireNonNull(vouchers, "vouchers");
        Objects.requireNonNull(transactions, "transactions");
        Objects.requireNonNull(redemptionClaims, "redemptionClaims");
        Objects.requireNonNull(expiryRefundClaims, "expiryRefundClaims");
        Objects.requireNonNull(escrow, "escrow");
        Objects.requireNonNull(treasuryTransactions, "treasuryTransactions");
        Objects.requireNonNull(auditEvents, "auditEvents");
        Objects.requireNonNull(transferLogs, "transferLogs");
        Objects.requireNonNull(settings, "settings");
    }
}
