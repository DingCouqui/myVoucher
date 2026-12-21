package dev.myvoucher.database;

import dev.myvoucher.repository.Repositories;

import java.util.Objects;

/**
 * Factory assembling the SQLite repository implementations after migrations have finished.
 */
public final class SqliteRepositories {

    private SqliteRepositories() {
    }

    public static Repositories create(DatabaseManager database) {
        Objects.requireNonNull(database, "database");
        return new Repositories(
                new SqliteVoucherRepository(database),
                new SqliteVoucherTransactionRepository(database),
                new SqliteRedemptionClaimRepository(database),
                new SqliteExpiryRefundClaimRepository(database),
                new SqliteEscrowRepository(database),
                new SqliteTreasuryTransactionRepository(database),
                new SqliteAuditEventRepository(database),
                new SqliteVoucherTransferLogRepository(database),
                new SqlitePluginSettingsRepository(database)
        );
    }
}
