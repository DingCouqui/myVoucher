package dev.myvoucher.domain;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardBundleTest {

    @Test
    void bundleMustBeNonEmptyAndDefensivelyCopiesItsList() {
        assertThrows(IllegalArgumentException.class, () -> new RewardBundle(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new RewardBundle(java.util.Arrays.asList((RewardItem) null)));

        List<RewardItem> source = new ArrayList<>();
        source.add(new CurrencyReward(new Money(100, 2)));
        RewardBundle bundle = new RewardBundle(source);
        source.clear();

        assertEquals(1, bundle.items().size());
        assertThrows(UnsupportedOperationException.class, () -> bundle.items().clear());
    }

    @Test
    void currencyTotalSumsCurrencyRewardItemsOnly() {
        RewardBundle mixed = new RewardBundle(List.of(
                new CurrencyReward(new Money(100, 2)),
                new ItemReward(new byte[]{1, 2}, 1, null, null, "PAPER"),
                new CurrencyReward(new Money(50, 2))
        ));

        assertEquals(Optional.of(new Money(150, 2)), mixed.currencyTotal());
        RewardBundle itemOnly = new RewardBundle(List.of(
                new ItemReward(new byte[]{3}, 1, null, null, "PAPER")));
        assertEquals(Optional.empty(), itemOnly.currencyTotal());
    }

    @Test
    void currencyRewardMustBePositiveAndBundleRequiresOneScale() {
        assertThrows(IllegalArgumentException.class,
                () -> new CurrencyReward(Money.zero(2)));
        assertThrows(IllegalArgumentException.class, () -> new RewardBundle(List.of(
                new CurrencyReward(new Money(100, 2)),
                new CurrencyReward(new Money(50, 3))
        )));
    }

    @Test
    void itemRewardCopiesBytesAndComparesByContent() {
        byte[] input = {1, 2, 3};
        ItemReward reward = new ItemReward(input, 1, null, null, "PAPER");
        input[0] = 9;
        assertArrayEquals(new byte[]{1, 2, 3}, reward.itemBlob());

        byte[] returned = reward.itemBlob();
        returned[1] = 9;
        assertArrayEquals(new byte[]{1, 2, 3}, reward.itemBlob());

        ItemReward equal = new ItemReward(new byte[]{1, 2, 3}, 1, " ", "", " PAPER ");
        assertEquals(reward, equal);
        assertEquals(reward.hashCode(), equal.hashCode());
        assertNull(equal.providerName());
        assertNull(equal.providerItemId());
        assertEquals("PAPER", equal.material());
        assertNotEquals(reward, new ItemReward(new byte[]{1, 2, 4}, 1, null, null, "PAPER"));
    }

    @Test
    void itemRewardRejectsInvalidSnapshotOrIncompleteProviderMetadata() {
        assertThrows(IllegalArgumentException.class,
                () -> new ItemReward(new byte[0], 1, null, null, "PAPER"));
        assertThrows(IllegalArgumentException.class,
                () -> new ItemReward(new byte[]{1}, 0, null, null, "PAPER"));
        assertThrows(IllegalArgumentException.class,
                () -> new ItemReward(new byte[]{1}, 1, null, "some-id", "PAPER"));
    }
}
