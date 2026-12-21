package dev.myvoucher.domain;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EscrowObligationTest {

    private static final UUID BATCH = UUID.fromString("00000000-0000-0000-0000-000000000020");

    @Test
    void itemObligationValidatesCountsAndSettlement() {
        EscrowObligation.Item outstanding = new EscrowObligation.Item(BATCH, 0, 3);
        assertEquals(BATCH, outstanding.batchId());
        assertEquals(3, outstanding.outstandingUnits());
        assertFalse(outstanding.isSettled());
        assertTrue(new EscrowObligation.Item(BATCH, 0, 0).isSettled());
        assertThrows(IllegalArgumentException.class, () -> new EscrowObligation.Item(BATCH, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> new EscrowObligation.Item(BATCH, 0, -1));
    }

    @Test
    void currencyObligationUsesNonNegativeMoneyAndSettlement() {
        EscrowObligation.Currency outstanding =
                new EscrowObligation.Currency(BATCH, new Money(100, 2));
        assertEquals(BATCH, outstanding.batchId());
        assertFalse(outstanding.isSettled());
        assertTrue(new EscrowObligation.Currency(BATCH, Money.zero(2)).isSettled());
        assertThrows(IllegalArgumentException.class, () -> new Money(-100, 2));
        assertThrows(NullPointerException.class, () -> new EscrowObligation.Currency(BATCH, null));
    }
}
