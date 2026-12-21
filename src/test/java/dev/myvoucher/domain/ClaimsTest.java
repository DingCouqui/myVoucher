package dev.myvoucher.domain;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ClaimsTest {

    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000010");
    private static final UUID BATCH = UUID.fromString("00000000-0000-0000-0000-000000000011");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000012");
    private static final Instant CREATED = Instant.parse("2026-01-01T00:00:00.123456Z");
    private static final Instant DELIVERED = Instant.parse("2026-01-01T00:00:05.987654Z");

    @Test
    void redemptionClaimLifecycle() {
        RedemptionClaim open = RedemptionClaim.open(ID, BATCH, PLAYER, CREATED);
        assertEquals(RedemptionClaim.Status.OPEN, open.status());
        assertNull(open.deliveredAt());
        assertEquals(Instant.parse("2026-01-01T00:00:00.123Z"), open.createdAt());

        RedemptionClaim delivered = open.markDelivered(DELIVERED);
        assertEquals(RedemptionClaim.Status.DELIVERED, delivered.status());
        assertEquals(Instant.parse("2026-01-01T00:00:05.987Z"), delivered.deliveredAt());
        assertThrows(IllegalStateException.class, () -> delivered.markDelivered(DELIVERED));
        assertThrows(IllegalStateException.class, delivered::close);

        RedemptionClaim closed = open.close();
        assertEquals(RedemptionClaim.Status.CLOSED, closed.status());
        assertNull(closed.deliveredAt());
        assertThrows(IllegalStateException.class, closed::close);

        assertThrows(IllegalArgumentException.class,
                () -> new RedemptionClaim(ID, BATCH, PLAYER, RedemptionClaim.Status.DELIVERED, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> new RedemptionClaim(ID, BATCH, PLAYER, RedemptionClaim.Status.OPEN, CREATED, DELIVERED));
        assertThrows(IllegalArgumentException.class, () -> open.markDelivered(CREATED.minusMillis(1)));
    }

    @Test
    void expiryRefundClaimLifecycleAndValidation() {
        ExpiryRefundClaim open = ExpiryRefundClaim.open(BATCH, PLAYER, 3, CREATED);
        assertEquals(ExpiryRefundClaim.Status.OPEN, open.status());
        assertNull(open.closedAt());

        ExpiryRefundClaim delivered = open.markDelivered(DELIVERED);
        assertEquals(ExpiryRefundClaim.Status.DELIVERED, delivered.status());
        assertEquals(Instant.parse("2026-01-01T00:00:05.987Z"), delivered.closedAt());
        assertThrows(IllegalStateException.class, () -> delivered.markDelivered(DELIVERED));
        assertThrows(IllegalArgumentException.class, () -> open.markDelivered(CREATED.minusMillis(1)));

        assertThrows(IllegalArgumentException.class,
                () -> ExpiryRefundClaim.open(BATCH, PLAYER, 0, CREATED));
        assertThrows(IllegalArgumentException.class,
                () -> new ExpiryRefundClaim(BATCH, PLAYER, 1, ExpiryRefundClaim.Status.DELIVERED, CREATED, null));
        assertThrows(IllegalArgumentException.class,
                () -> new ExpiryRefundClaim(BATCH, PLAYER, 1, ExpiryRefundClaim.Status.OPEN, CREATED, DELIVERED));
    }
}
