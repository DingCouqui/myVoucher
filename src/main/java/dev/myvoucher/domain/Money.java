package dev.myvoucher.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Non-negative integer amount in minor currency units with an explicit decimal scale.
 * Binary floating-point values are never accepted as an input representation.
 */
public record Money(long minorUnits, int scale) {

    public static final int MAX_SCALE = 18;

    public Money {
        if (scale < 0 || scale > MAX_SCALE) {
            throw new IllegalArgumentException("scale must be between 0 and " + MAX_SCALE);
        }
        if (minorUnits < 0) {
            throw new IllegalArgumentException("money must not be negative");
        }
    }

    public static Money zero(int scale) {
        return new Money(0, scale);
    }

    /**
     * Parses a non-negative decimal string at the given scale. Values with more precision than the
     * scale, invalid text, or values outside the {@code long} minor-unit range are rejected.
     */
    public static Money fromDecimal(String decimal, int scale) {
        Objects.requireNonNull(decimal, "decimal");
        if (scale < 0 || scale > MAX_SCALE) {
            throw new IllegalArgumentException("scale must be between 0 and " + MAX_SCALE);
        }
        String trimmed = decimal.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("decimal amount must not be blank");
        }
        final BigDecimal parsed;
        try {
            parsed = new BigDecimal(trimmed);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid decimal amount: " + decimal, e);
        }
        if (parsed.signum() < 0) {
            throw new IllegalArgumentException("money must not be negative");
        }
        if (parsed.stripTrailingZeros().scale() > scale) {
            throw new IllegalArgumentException(
                    "amount has more decimal places than scale " + scale + ": " + decimal);
        }
        try {
            long minor = parsed.movePointRight(scale).longValueExact();
            return new Money(minor, scale);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("amount does not fit in minor-unit range: " + decimal, e);
        }
    }

    public Money plus(Money other) {
        requireSameScale(other);
        return new Money(Math.addExact(minorUnits, other.minorUnits), scale);
    }

    public Money minus(Money other) {
        requireSameScale(other);
        if (other.minorUnits > minorUnits) {
            throw new IllegalArgumentException("subtraction would make money negative");
        }
        return new Money(minorUnits - other.minorUnits, scale);
    }

    public Money multiply(long quantity) {
        if (quantity < 0) {
            throw new IllegalArgumentException("quantity must not be negative");
        }
        return new Money(Math.multiplyExact(minorUnits, quantity), scale);
    }

    public boolean isZero() {
        return minorUnits == 0;
    }

    public boolean isPositive() {
        return minorUnits > 0;
    }

    public BigDecimal toDecimal() {
        return BigDecimal.valueOf(minorUnits, scale);
    }

    private void requireSameScale(Money other) {
        Objects.requireNonNull(other, "other");
        if (scale != other.scale) {
            throw new IllegalArgumentException(
                    "money scales differ: " + scale + " and " + other.scale);
        }
    }
}
