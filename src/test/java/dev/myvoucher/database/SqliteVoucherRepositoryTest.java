package dev.myvoucher.database;

import dev.myvoucher.domain.BatchStatus;
import dev.myvoucher.domain.CurrencyReward;
import dev.myvoucher.domain.EscrowObligation;
import dev.myvoucher.domain.ItemReward;
import dev.myvoucher.domain.Money;
import dev.myvoucher.domain.RewardBundle;
import dev.myvoucher.domain.VoucherBatch;
import dev.myvoucher.domain.VoucherMode;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteVoucherRepositoryTest extends RepositoryTestBase {

    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00.123Z");
    private static final Instant EXPIRES = Instant.parse("2026-01-01T01:00:00Z");

    @Test
    void activateBatchRoundTripsTermsRewardsAndInitialEscrow() throws Exception {
        UUID issuer = uuid(1);
        UUID bound = uuid(2);
        UUID batchId = uuid(3);
        UUID issuanceTxnId = uuid(4);
        RewardBundle bundle = new RewardBundle(List.of(
                new ItemReward(new byte[]{1, 2, 3}, 2, "oraxen", "custom:sword", "DIAMOND_SWORD"),
                new CurrencyReward(new Money(250, 2)),
                new ItemReward(new byte[]{4, 5}, 1, null, null, "PAPER")
        ));
        VoucherBatch batch = VoucherBatch.issue(
                batchId, issuanceTxnId, issuer, VoucherMode.BOUND, bound, bundle,
                4, 2, CREATED, EXPIRES);

        repositories.vouchers().activateBatch(batch);

        assertEquals(batch, repositories.vouchers().findById(batchId).orElseThrow());
        assertEquals(batch, repositories.vouchers().findByIssuanceTxnId(issuanceTxnId).orElseThrow());
        assertEquals(List.of(batch), repositories.vouchers().findByIssuer(issuer));
        assertEquals(List.of(batch), repositories.vouchers().findAll());
        assertTrue(repositories.vouchers().findById(uuid(99)).isEmpty());

        assertEquals(List.of(
                new EscrowObligation.Item(batchId, 0, 4),
                new EscrowObligation.Item(batchId, 2, 4),
                new EscrowObligation.Currency(batchId, new Money(1000, 2))
        ), repositories.escrow().findByBatchId(batchId));
    }

    @Test
    void activationEnforcesFreshBatchAndUniqueIds() throws Exception {
        VoucherBatch batch = freeBatch(uuid(10), uuid(11), 2, null);
        repositories.vouchers().activateBatch(batch);

        VoucherBatch sameIssuance = VoucherBatch.issue(
                uuid(12), batch.issuanceTxnId(), batch.issuerUuid(), VoucherMode.FREE, null,
                batch.rewardBundle(), 2, 2, CREATED, null);
        assertThrows(SQLException.class, () -> repositories.vouchers().activateBatch(sameIssuance));
        assertTrue(repositories.vouchers().findById(uuid(12)).isEmpty());
        assertTrue(repositories.escrow().findByBatchId(uuid(12)).isEmpty());

        VoucherBatch alreadyRedeemed = batch.redeemOne(uuid(13), CREATED.plusSeconds(1));
        assertThrows(IllegalArgumentException.class,
                () -> repositories.vouchers().activateBatch(alreadyRedeemed));
        assertEquals(batch, repositories.vouchers().findById(batch.batchId()).orElseThrow());
    }

    @Test
    void activationRollsBackBatchRewardsAndItemEscrowWhenCurrencyCalculationFails() throws Exception {
        UUID batchId = uuid(15);
        UUID issuanceTxnId = uuid(16);
        RewardBundle bundle = new RewardBundle(List.of(
                new ItemReward(new byte[]{1}, 1, null, null, "PAPER"),
                new CurrencyReward(new Money(Long.MAX_VALUE, 2))
        ));
        VoucherBatch overflowing = VoucherBatch.issue(
                batchId, issuanceTxnId, uuid(17), VoucherMode.FREE, null,
                bundle, 2, 2, CREATED, null);

        assertThrows(ArithmeticException.class,
                () -> repositories.vouchers().activateBatch(overflowing));

        assertTrue(repositories.vouchers().findById(batchId).isEmpty());
        assertTrue(repositories.vouchers().findByIssuanceTxnId(issuanceTxnId).isEmpty());
        assertTrue(repositories.escrow().findByBatchId(batchId).isEmpty());
        long rewardRows = database.withConnection(connection -> {
            try (Statement query = connection.createStatement();
                 java.sql.ResultSet resultSet = query.executeQuery(
                         "SELECT COUNT(*) FROM voucher_rewards WHERE batch_id = '" + batchId + "'")) {
                resultSet.next();
                return resultSet.getLong(1);
            }
        });
        assertEquals(0, rewardRows);
    }

    @Test
    void reserveOneQuotaIsConditionalOnModeRemainingAndExpiry() throws Exception {
        UUID freeId = uuid(20);
        VoucherBatch free = freeBatch(freeId, uuid(21), 2, EXPIRES);
        repositories.vouchers().activateBatch(free);
        UUID redeemer = uuid(22);

        assertTrue(repositories.vouchers().reserveOneQuota(freeId, redeemer, CREATED.plusSeconds(1)));
        assertEquals(1, repositories.vouchers().findById(freeId).orElseThrow().redeemedQuantity());
        assertTrue(repositories.vouchers().reserveOneQuota(freeId, redeemer, CREATED.plusSeconds(2)));
        assertFalse(repositories.vouchers().reserveOneQuota(freeId, redeemer, CREATED.plusSeconds(3)));
        assertEquals(2, repositories.vouchers().findById(freeId).orElseThrow().redeemedQuantity());
        assertEquals(0, repositories.vouchers().findById(freeId).orElseThrow().remainingQuantity());

        UUID boundId = uuid(23);
        UUID boundPlayer = uuid(24);
        VoucherBatch bound = VoucherBatch.issue(
                boundId, uuid(25), uuid(26), VoucherMode.BOUND, boundPlayer,
                new RewardBundle(List.of(new CurrencyReward(new Money(100, 2)))),
                1, 2, CREATED, null);
        repositories.vouchers().activateBatch(bound);
        assertFalse(repositories.vouchers().reserveOneQuota(boundId, redeemer, CREATED.plusSeconds(1)));
        assertEquals(0, repositories.vouchers().findById(boundId).orElseThrow().redeemedQuantity());
        assertTrue(repositories.vouchers().reserveOneQuota(boundId, boundPlayer, CREATED.plusSeconds(1)));

        UUID expiringId = uuid(27);
        repositories.vouchers().activateBatch(freeBatch(expiringId, uuid(28), 1, EXPIRES));
        assertFalse(repositories.vouchers().reserveOneQuota(expiringId, redeemer, EXPIRES));
        assertEquals(0, repositories.vouchers().findById(expiringId).orElseThrow().redeemedQuantity());
    }

    @Test
    void expiryChangesOnlyStatusAndDueBatchesAreListedInOrder() throws Exception {
        UUID first = uuid(30);
        UUID second = uuid(31);
        UUID noExpiry = uuid(32);
        VoucherBatch firstBatch = freeBatch(first, uuid(33), 2, EXPIRES);
        VoucherBatch secondBatch = freeBatch(second, uuid(34), 2, EXPIRES.plusSeconds(60));
        VoucherBatch noExpiryBatch = freeBatch(noExpiry, uuid(35), 2, null);
        for (VoucherBatch batch : List.of(firstBatch, secondBatch, noExpiryBatch)) {
            repositories.vouchers().activateBatch(batch);
        }
        assertTrue(repositories.vouchers().reserveOneQuota(first, uuid(36), CREATED.plusSeconds(1)));

        assertTrue(repositories.vouchers().findDueBatchIds(EXPIRES.minusMillis(1)).isEmpty());
        assertEquals(List.of(first), repositories.vouchers().findDueBatchIds(EXPIRES));
        assertFalse(repositories.vouchers().expireIfDue(first, EXPIRES.minusMillis(1)));
        assertTrue(repositories.vouchers().expireIfDue(first, EXPIRES));
        VoucherBatch expired = repositories.vouchers().findById(first).orElseThrow();
        assertEquals(BatchStatus.EXPIRED, expired.status());
        assertEquals(2, expired.totalQuantity());
        assertEquals(1, expired.redeemedQuantity());
        assertEquals(1, expired.remainingQuantity());
        assertFalse(repositories.vouchers().expireIfDue(first, EXPIRES.plusSeconds(1)));

        assertEquals(List.of(second), repositories.vouchers().findDueBatchIds(EXPIRES.plusSeconds(60)));
        assertFalse(repositories.vouchers().expireIfDue(noExpiry, EXPIRES.plusSeconds(3600)));
    }

    private static VoucherBatch freeBatch(
            UUID batchId, UUID issuanceTxnId, int quantity, Instant expiresAt) {
        return VoucherBatch.issue(
                batchId, issuanceTxnId, uuid(900), VoucherMode.FREE, null,
                new RewardBundle(List.of(new CurrencyReward(new Money(100, 2)))),
                quantity, 2, CREATED, expiresAt);
    }

    private static UUID uuid(int suffix) {
        return UUID.fromString("00000000-0000-0000-0000-" + String.format("%012d", suffix));
    }
}
