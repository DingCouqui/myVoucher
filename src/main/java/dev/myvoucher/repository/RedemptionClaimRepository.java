package dev.myvoucher.repository;

import dev.myvoucher.domain.RedemptionClaim;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence boundary for redemption reward claims.
 */
public interface RedemptionClaimRepository {

    Optional<RedemptionClaim> findById(UUID redemptionId) throws SQLException;

    List<RedemptionClaim> findByBatchId(UUID batchId) throws SQLException;

    void insert(RedemptionClaim claim) throws SQLException;

    void update(RedemptionClaim claim) throws SQLException;

    /**
     * In one SQLite transaction: conditionally consumes one quota unit and inserts an OPEN claim.
     * The REDEEM transaction header for {@code redemptionId} must already exist (its FK is checked
     * by the insert). Returns false without inserting a claim when quota/batch/expiry/binding
     * checks fail.
     */
    boolean reserveQuotaAndOpenClaim(
            UUID redemptionId, UUID batchId, UUID redeemerUuid, Instant now) throws SQLException;
}
