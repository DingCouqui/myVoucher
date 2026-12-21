package dev.myvoucher.domain;

/**
 * One item or currency amount in a single-voucher reward bundle.
 */
public sealed interface RewardItem permits ItemReward, CurrencyReward {
}
