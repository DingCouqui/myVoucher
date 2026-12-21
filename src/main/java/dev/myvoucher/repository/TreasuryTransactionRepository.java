package dev.myvoucher.repository;

import dev.myvoucher.domain.TreasuryStatus;
import dev.myvoucher.domain.TreasuryTransaction;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for fee-collection evidence. These rows are never escrow balances.
 */
public interface TreasuryTransactionRepository {

    Optional<TreasuryTransaction> findById(UUID treasuryTxnId) throws SQLException;

    Optional<TreasuryTransaction> findByIssuanceTxnId(UUID issuanceTxnId) throws SQLException;

    List<TreasuryTransaction> findByStatus(TreasuryStatus status) throws SQLException;

    void insert(TreasuryTransaction transaction) throws SQLException;

    void update(TreasuryTransaction transaction) throws SQLException;
}
