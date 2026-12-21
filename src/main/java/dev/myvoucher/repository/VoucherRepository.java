package dev.myvoucher.repository;

import dev.myvoucher.domain.VoucherBatch;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for batch terms, reward definitions, initial escrow creation and quota
 * changes.
 */
public interface VoucherRepository {

    /**
     * Inserts an ACTIVE batch, its reward definitions and its fully funded initial escrow rows in
     * one transaction.
     */
    void activateBatch(VoucherBatch batch) throws SQLException;

    Optional<VoucherBatch> findById(UUID batchId) throws SQLException;

    Optional<VoucherBatch> findByIssuanceTxnId(UUID issuanceTxnId) throws SQLException;

    List<VoucherBatch> findByIssuer(UUID issuerUuid) throws SQLException;

    List<VoucherBatch> findAll() throws SQLException;

    /**
     * Performs the conditional one-voucher quota decrement from ARCHITECTURE.md. Returns true only
     * when exactly one batch row changed.
     */
    boolean reserveOneQuota(UUID batchId, UUID redeemerUuid, Instant now) throws SQLException;

    /**
     * Moves an ACTIVE, due batch to EXPIRED without changing any count. Returns true when changed.
     */
    boolean expireIfDue(UUID batchId, Instant now) throws SQLException;

    List<UUID> findDueBatchIds(Instant now) throws SQLException;
}
