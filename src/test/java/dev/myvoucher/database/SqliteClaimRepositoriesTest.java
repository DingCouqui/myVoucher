package dev.myvoucher.database;

import dev.myvoucher.domain.CurrencyReward;
import dev.myvoucher.domain.ExpiryRefundClaim;
import dev.myvoucher.domain.Money;
import dev.myvoucher.domain.RedemptionClaim;
import dev.myvoucher.domain.RewardBundle;
import dev.myvoucher.domain.VoucherBatch;
import dev.myvoucher.domain.VoucherMode;
import dev.myvoucher.domain.VoucherTransaction;
import dev.myvoucher.domain.VoucherTransactionType;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteClaimRepositoriesTest extends RepositoryTestBase {

    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00.123Z");

    @Test
    void reservationAtomicallyConsumesQuotaAndRoundTripsClaimLifecycle() throws Exception {
        UUID batchId = uuid(201);
        UUID redeemer = uuid(202);
        VoucherBatch batch = freeBatch(batchId, uuid(203), 2);
        repositories.vouchers().activateBatch(batch);

        UUID firstId = uuid(204);
        UUID secondId = uuid(205);
        Instant firstNow = CREATED.plusSeconds(1);
        Instant secondNow = CREATED.plusSeconds(2);
        insertRedeemTransaction(firstId, batchId, redeemer, firstNow);
        insertRedeemTransaction(secondId, batchId, redeemer, secondNow);
        assertTrue(repositories.redemptionClaims()
                .reserveQuotaAndOpenClaim(firstId, batchId, redeemer, firstNow));
        assertEquals(RedemptionClaim.open(firstId, batchId, redeemer, firstNow),
                repositories.redemptionClaims().findById(firstId).orElseThrow());
        assertEquals(batch.redeemOne(redeemer, firstNow),
                repositories.vouchers().findById(batchId).orElseThrow());

        assertTrue(repositories.redemptionClaims()
                .reserveQuotaAndOpenClaim(secondId, batchId, redeemer, secondNow));
        UUID rejectedId = uuid(206);
        assertFalse(repositories.redemptionClaims()
                .reserveQuotaAndOpenClaim(rejectedId, batchId, redeemer, secondNow.plusSeconds(1)));
        assertTrue(repositories.redemptionClaims().findById(rejectedId).isEmpty());
        assertEquals(2, repositories.vouchers().findById(batchId).orElseThrow().redeemedQuantity());
        assertEquals(0, repositories.vouchers().findById(batchId).orElseThrow().remainingQuantity());

        Instant deliveredAt = secondNow.plusSeconds(5);
        RedemptionClaim delivered = repositories.redemptionClaims().findById(firstId).orElseThrow()
                .markDelivered(deliveredAt);
        repositories.redemptionClaims().update(delivered);
        assertEquals(delivered, repositories.redemptionClaims().findById(firstId).orElseThrow());

        RedemptionClaim closed = repositories.redemptionClaims().findById(secondId).orElseThrow().close();
        repositories.redemptionClaims().update(closed);
        assertEquals(closed, repositories.redemptionClaims().findById(secondId).orElseThrow());
        assertEquals(List.of(delivered, closed),
                repositories.redemptionClaims().findByBatchId(batchId));
    }

    @Test
    void reservationRespectsBoundPlayerAndExpiry() throws Exception {
        UUID boundPlayer = uuid(212);
        UUID batchId = uuid(211);
        VoucherBatch bound = VoucherBatch.issue(
                batchId, uuid(213), uuid(214), VoucherMode.BOUND, boundPlayer,
                new RewardBundle(List.of(new CurrencyReward(new Money(100, 2)))),
                1, 2, CREATED, CREATED.plusSeconds(60));
        repositories.vouchers().activateBatch(bound);

        UUID wrongPlayerRequest = uuid(215);
        assertFalse(repositories.redemptionClaims().reserveQuotaAndOpenClaim(
                wrongPlayerRequest, batchId, uuid(216), CREATED.plusSeconds(1)));
        assertTrue(repositories.redemptionClaims().findById(wrongPlayerRequest).isEmpty());
        assertTrue(repositories.redemptionClaims().findByBatchId(batchId).isEmpty());
        assertEquals(1, repositories.vouchers().findById(batchId).orElseThrow().remainingQuantity());

        UUID expiredRequest = uuid(217);
        assertFalse(repositories.redemptionClaims().reserveQuotaAndOpenClaim(
                expiredRequest, batchId, boundPlayer, CREATED.plusSeconds(60)));
        assertTrue(repositories.redemptionClaims().findById(expiredRequest).isEmpty());

        UUID validRequest = uuid(218);
        insertRedeemTransaction(validRequest, batchId, boundPlayer, CREATED.plusSeconds(59));
        assertTrue(repositories.redemptionClaims().reserveQuotaAndOpenClaim(
                validRequest, batchId, boundPlayer, CREATED.plusSeconds(59)));
        assertEquals(0, repositories.vouchers().findById(batchId).orElseThrow().remainingQuantity());
    }

    @Test
    void duplicateClaimRollsBackQuotaDecrementAndClaimInsert() throws Exception {
        UUID batchA = uuid(220);
        UUID batchB = uuid(221);
        UUID redeemer = uuid(222);
        VoucherBatch a = freeBatch(batchA, uuid(223), 1);
        VoucherBatch b = freeBatch(batchB, uuid(224), 1);
        repositories.vouchers().activateBatch(a);
        repositories.vouchers().activateBatch(b);

        UUID duplicateId = uuid(225);
        insertRedeemTransaction(duplicateId, batchA, redeemer, CREATED.plusSeconds(1));
        assertTrue(repositories.redemptionClaims()
                .reserveQuotaAndOpenClaim(duplicateId, batchA, redeemer, CREATED.plusSeconds(1)));
        assertThrows(SQLException.class, () -> repositories.redemptionClaims()
                .reserveQuotaAndOpenClaim(duplicateId, batchB, redeemer, CREATED.plusSeconds(2)));

        assertEquals(b, repositories.vouchers().findById(batchB).orElseThrow());
        assertTrue(repositories.redemptionClaims().findByBatchId(batchB).isEmpty());
        assertEquals(batchA, repositories.redemptionClaims().findById(duplicateId).orElseThrow().batchId());
    }

    @Test
    void expiryRefundClaimRoundTripsAndIsUniquePerBatch() throws Exception {
        UUID batchId = uuid(230);
        UUID issuer = uuid(231);
        VoucherBatch batch = freeBatch(batchId, uuid(232), 3);
        repositories.vouchers().activateBatch(batch);

        Instant openedAt = CREATED.plusSeconds(10);
        ExpiryRefundClaim open = ExpiryRefundClaim.open(batchId, issuer, 3, openedAt);
        repositories.expiryRefundClaims().insert(open);
        assertEquals(open, repositories.expiryRefundClaims().findByBatchId(batchId).orElseThrow());
        assertEquals(List.of(open), repositories.expiryRefundClaims().findOpenByIssuer(issuer));
        assertEquals(List.of(open), repositories.expiryRefundClaims().findAll());

        ExpiryRefundClaim delivered = open.markDelivered(openedAt.plusSeconds(5));
        repositories.expiryRefundClaims().update(delivered);
        assertEquals(delivered, repositories.expiryRefundClaims().findByBatchId(batchId).orElseThrow());
        assertTrue(repositories.expiryRefundClaims().findOpenByIssuer(issuer).isEmpty());

        assertThrows(SQLException.class, () -> repositories.expiryRefundClaims().insert(open));
        assertEquals(delivered, repositories.expiryRefundClaims().findByBatchId(batchId).orElseThrow());
    }

    private static VoucherBatch freeBatch(UUID batchId, UUID issuanceTxnId, int quantity) {
        return VoucherBatch.issue(
                batchId, issuanceTxnId, uuid(900), VoucherMode.FREE, null,
                new RewardBundle(List.of(new CurrencyReward(new Money(100, 2)))),
                quantity, 2, CREATED, null);
    }

    private void insertRedeemTransaction(
            UUID redemptionId, UUID batchId, UUID redeemer, Instant createdAt) throws SQLException {
        repositories.transactions().insert(VoucherTransaction.create(
                redemptionId, VoucherTransactionType.REDEEM, batchId, redeemer, createdAt));
    }

    private static UUID uuid(int suffix) {
        return UUID.fromString("00000000-0000-0000-0000-" + String.format("%012d", suffix));
    }
}
