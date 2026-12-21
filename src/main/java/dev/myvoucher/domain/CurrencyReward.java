package dev.myvoucher.domain;

import java.util.Objects;

/**
 * A positive Vault currency amount in one reward bundle.
 */
public record CurrencyReward(Money amount) implements RewardItem {

    public CurrencyReward {
        Objects.requireNonNull(amount, "amount");
        if (!amount.isPositive()) {
            throw new IllegalArgumentException("currency reward must be greater than zero");
        }
    }
}
