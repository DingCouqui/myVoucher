package dev.myvoucher.repository;

import dev.myvoucher.domain.EscrowObligation;
import dev.myvoucher.domain.Money;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for outstanding item and currency escrow obligations.
 */
public interface EscrowRepository {

    /**
     * Returns item rows ordered by line number followed by the currency row when present.
     */
    List<EscrowObligation> findByBatchId(UUID batchId) throws SQLException;

    Optional<EscrowObligation.Item> findItem(UUID batchId, int lineNo) throws SQLException;

    Optional<EscrowObligation.Currency> findCurrency(UUID batchId) throws SQLException;

    /**
     * Conditionally decrements one item escrow row; false when the requested units are not
     * outstanding.
     */
    boolean releaseItem(UUID batchId, int lineNo, int units) throws SQLException;

    /**
     * Conditionally decrements the batch currency escrow using money at the batch's fixed scale.
     */
    boolean releaseCurrency(UUID batchId, Money amount) throws SQLException;
}
