package dev.myvoucher.repository;

import dev.myvoucher.domain.VoucherTransaction;
import dev.myvoucher.domain.VoucherTransactionState;
import dev.myvoucher.domain.VoucherTransactionStep;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for transaction headers and write-ahead steps.
 */
public interface VoucherTransactionRepository {

    Optional<VoucherTransaction> findById(UUID txnId) throws SQLException;

    List<VoucherTransaction> findByBatchId(UUID batchId) throws SQLException;

    List<VoucherTransaction> findByState(VoucherTransactionState state) throws SQLException;

    List<VoucherTransaction> findAll() throws SQLException;

    void insert(VoucherTransaction transaction) throws SQLException;

    /**
     * Updates only mutable columns: state, manual_retry_used, updated_at and error_code.
     */
    void update(VoucherTransaction transaction) throws SQLException;

    List<VoucherTransactionStep> findSteps(UUID txnId) throws SQLException;

    Optional<VoucherTransactionStep> findStep(UUID txnId, int stepNo) throws SQLException;

    void insertStep(VoucherTransactionStep step) throws SQLException;

    /**
     * Updates only status, evidence and updated_at for the identified (txn_id, step_no).
     */
    void updateStep(VoucherTransactionStep step) throws SQLException;
}
