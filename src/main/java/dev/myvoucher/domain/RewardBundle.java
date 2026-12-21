package dev.myvoucher.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The complete single-voucher reward. Every batch shares one immutable bundle.
 */
public record RewardBundle(List<RewardItem> items) {

    public RewardBundle {
        Objects.requireNonNull(items, "items");
        if (items.isEmpty()) {
            throw new IllegalArgumentException("reward bundle must contain at least one item");
        }
        List<RewardItem> copy = new ArrayList<>(items.size());
        Integer currencyScale = null;
        for (RewardItem item : items) {
            if (item == null) {
                throw new IllegalArgumentException("reward bundle must not contain null items");
            }
            if (item instanceof CurrencyReward currency) {
                int scale = currency.amount().scale();
                if (currencyScale == null) {
                    currencyScale = scale;
                } else if (currencyScale != scale) {
                    throw new IllegalArgumentException(
                            "all currency items in a bundle must use the same scale");
                }
            }
            copy.add(item);
        }
        items = List.copyOf(copy);
    }

    /**
     * Sum of all currency reward items, or empty for an item-only bundle.
     */
    public Optional<Money> currencyTotal() {
        Money total = null;
        for (RewardItem item : items) {
            if (item instanceof CurrencyReward currency) {
                total = total == null ? currency.amount() : total.plus(currency.amount());
            }
        }
        return Optional.ofNullable(total);
    }
}
