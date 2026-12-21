package dev.myvoucher.database;

import dev.myvoucher.domain.CurrencyReward;
import dev.myvoucher.domain.EscrowObligation;
import dev.myvoucher.domain.ItemReward;
import dev.myvoucher.domain.Money;
import dev.myvoucher.domain.RewardBundle;
import dev.myvoucher.domain.VoucherBatch;
import dev.myvoucher.domain.VoucherMode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SqliteEscrowRepositoryTest extends RepositoryTestBase {

    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00.123Z");

    @Test
    void conditionalReleasesNeverMakeOutstandingBalancesNegative() throws Exception {
        UUID batchId = UUID.fromString("00000000-0000-0000-0000-000000000101");
        RewardBundle bundle = new RewardBundle(List.of(
                new ItemReward(new byte[]{7}, 1, null, null, "PAPER"),
                new CurrencyReward(new Money(250, 2)),
                new ItemReward(new byte[]{8}, 1, null, null, "EMERALD")
        ));
        VoucherBatch batch = VoucherBatch.issue(
                batchId, UUID.fromString("00000000-0000-0000-0000-000000000102"),
                UUID.fromString("00000000-0000-0000-0000-000000000103"),
                VoucherMode.FREE, null, bundle, 4, 2, CREATED, null);
        repositories.vouchers().activateBatch(batch);

        assertTrue(repositories.escrow().releaseItem(batchId, 0, 1));
        assertEquals(3, repositories.escrow().findItem(batchId, 0).orElseThrow().outstandingUnits());
        assertFalse(repositories.escrow().releaseItem(batchId, 0, 4));
        assertFalse(repositories.escrow().releaseItem(batchId, 1, 1));
        assertTrue(repositories.escrow().findItem(batchId, 1).isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> repositories.escrow().releaseItem(batchId, 0, 0));

        assertTrue(repositories.escrow().releaseCurrency(batchId, new Money(100, 2)));
        assertEquals(new Money(900, 2),
                repositories.escrow().findCurrency(batchId).orElseThrow().outstandingAmount());
        assertFalse(repositories.escrow().releaseCurrency(batchId, new Money(901, 2)));
        assertFalse(repositories.escrow().releaseCurrency(batchId, new Money(100, 3)));
        assertEquals(new Money(900, 2),
                repositories.escrow().findCurrency(batchId).orElseThrow().outstandingAmount());

        assertTrue(repositories.escrow().releaseItem(batchId, 2, 4));
        assertEquals(0, repositories.escrow().findItem(batchId, 2).orElseThrow().outstandingUnits());
        assertTrue(repositories.escrow().releaseCurrency(batchId, new Money(900, 2)));
        assertTrue(repositories.escrow().findCurrency(batchId).orElseThrow().isSettled());
    }

    @Test
    void itemOnlyBatchHasNoCurrencyObligationRow() throws Exception {
        UUID batchId = UUID.fromString("00000000-0000-0000-0000-000000000111");
        RewardBundle bundle = new RewardBundle(List.of(
                new ItemReward(new byte[]{9}, 1, null, null, "PAPER")));
        VoucherBatch batch = VoucherBatch.issue(
                batchId, UUID.fromString("00000000-0000-0000-0000-000000000112"),
                UUID.fromString("00000000-0000-0000-0000-000000000113"),
                VoucherMode.FREE, null, bundle, 3, 2, CREATED, null);
        repositories.vouchers().activateBatch(batch);

        assertEquals(List.of(new EscrowObligation.Item(batchId, 0, 3)),
                repositories.escrow().findByBatchId(batchId));
        assertTrue(repositories.escrow().findCurrency(batchId).isEmpty());
    }
}
