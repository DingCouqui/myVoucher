package dev.myvoucher.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoucherBatchTest {

    private static final UUID BATCH = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ISSUE_TXN = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID ISSUER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID BOUND = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-000000000005");
    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00.123456Z");
    private static final Instant EXPIRES = Instant.parse("2026-01-01T01:00:00Z");

    @Test
    void issueStartsActiveWithFullRemainingQuantity() {
        VoucherBatch batch = issue(VoucherMode.FREE, null, new Money(500, 2), 10, 2, EXPIRES);

        assertEquals(BatchStatus.ACTIVE, batch.status());
        assertEquals(10, batch.totalQuantity());
        assertEquals(0, batch.redeemedQuantity());
        assertEquals(10, batch.remainingQuantity());
        assertEquals(Instant.parse("2026-01-01T00:00:00.123Z"), batch.createdAt());
        assertTrue(batch.canRedeem(OTHER, CREATED));
    }

    @Test
    void rejectsModeBoundAndQuantityInvariantViolations() {
        RewardBundle bundle = bundle(new Money(100, 2));
        assertThrows(IllegalArgumentException.class,
                () -> VoucherBatch.issue(BATCH, ISSUE_TXN, ISSUER, VoucherMode.BOUND, null,
                        bundle, 1, 2, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> VoucherBatch.issue(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, BOUND,
                        bundle, 1, 2, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> VoucherBatch.issue(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null,
                        bundle, 0, 2, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> new VoucherBatch(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null, bundle,
                        5, 3, 1, BatchStatus.ACTIVE, 2, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> new VoucherBatch(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null, bundle,
                        5, -1, 6, BatchStatus.ACTIVE, 2, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> VoucherBatch.issue(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null,
                        bundle, 1, 2, CREATED, CREATED));
        assertThrows(IllegalArgumentException.class,
                () -> VoucherBatch.issue(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null,
                        bundle, 1, 2, CREATED, CREATED.minusMillis(1)));
    }

    @Test
    void currencyScaleMustMatchTheBatchSnapshot() {
        RewardBundle threeDecimalCurrency = bundle(new Money(100, 3));
        assertThrows(IllegalArgumentException.class,
                () -> VoucherBatch.issue(BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null,
                        threeDecimalCurrency, 1, 2, CREATED, null));
        VoucherBatch valid = VoucherBatch.issue(
                BATCH, ISSUE_TXN, ISSUER, VoucherMode.FREE, null, threeDecimalCurrency,
                1, 3, CREATED, null);
        assertEquals(3, valid.currencyScale());
    }

    @Test
    void redeemOneChecksActiveRemainingExpiryAndBinding() {
        VoucherBatch free = issue(VoucherMode.FREE, null, new Money(100, 2), 2, 2, EXPIRES);
        VoucherBatch afterOne = free.redeemOne(OTHER, CREATED.plusSeconds(1));

        assertEquals(1, afterOne.redeemedQuantity());
        assertEquals(1, afterOne.remainingQuantity());
        assertEquals(2, afterOne.totalQuantity());
        assertEquals(0, free.redeemedQuantity()); // immutable snapshot
        assertTrue(free.canRedeem(OTHER, EXPIRES.minusMillis(1)));
        assertFalse(free.canRedeem(OTHER, EXPIRES));
        assertThrows(IllegalStateException.class, () -> free.redeemOne(OTHER, EXPIRES));
        assertThrows(IllegalStateException.class, () -> afterOne.redeemOne(OTHER, CREATED.plusSeconds(2))
                .redeemOne(OTHER, CREATED.plusSeconds(3)));

        VoucherBatch bound = issue(VoucherMode.BOUND, BOUND, new Money(100, 2), 3, 2, null);
        assertTrue(bound.canRedeem(BOUND, CREATED));
        assertFalse(bound.canRedeem(OTHER, CREATED));
        assertThrows(IllegalStateException.class, () -> bound.redeemOne(OTHER, CREATED));
        assertEquals(2, bound.redeemOne(BOUND, CREATED).remainingQuantity());
    }

    @Test
    void expiryDoesNotChangeCountsAndHandlesBoundary() {
        VoucherBatch batch = issue(VoucherMode.FREE, null, new Money(100, 2), 4, 2, EXPIRES);
        assertThrows(IllegalStateException.class, () -> batch.expireIfDue(EXPIRES.minusMillis(1)));

        VoucherBatch expired = batch.expireIfDue(EXPIRES);
        assertEquals(BatchStatus.EXPIRED, expired.status());
        assertEquals(batch.totalQuantity(), expired.totalQuantity());
        assertEquals(batch.redeemedQuantity(), expired.redeemedQuantity());
        assertEquals(batch.remainingQuantity(), expired.remainingQuantity());
        assertFalse(expired.canRedeem(OTHER, EXPIRES));
        assertSame(expired, expired.expireIfDue(EXPIRES.plusSeconds(5)));

        VoucherBatch noExpiry = issue(VoucherMode.FREE, null, new Money(100, 2), 1, 2, null);
        assertThrows(IllegalStateException.class,
                () -> noExpiry.expireIfDue(EXPIRES.plusSeconds(365)));
    }

    private static RewardBundle bundle(Money currency) {
        return new RewardBundle(List.of(new CurrencyReward(currency)));
    }

    private static VoucherBatch issue(
            VoucherMode mode, UUID bound, Money currency, int total, int scale, Instant expiresAt) {
        return VoucherBatch.issue(
                BATCH, ISSUE_TXN, ISSUER, mode, bound, bundle(currency),
                total, scale, CREATED, expiresAt);
    }
}
