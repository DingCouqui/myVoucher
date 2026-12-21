package dev.myvoucher.repository;

import dev.myvoucher.domain.ExpiryRefundClaim;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for expiry-refund claims belonging to issuers.
 */
public interface ExpiryRefundClaimRepository {

    Optional<ExpiryRefundClaim> findByBatchId(UUID batchId) throws SQLException;

    List<ExpiryRefundClaim> findAll() throws SQLException;

    List<ExpiryRefundClaim> findOpenByIssuer(UUID issuerUuid) throws SQLException;

    void insert(ExpiryRefundClaim claim) throws SQLException;

    void update(ExpiryRefundClaim claim) throws SQLException;
}
