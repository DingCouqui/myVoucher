package dev.myvoucher.domain;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoneyTest {

    @Test
    void parsesDecimalTextIntoExactMinorUnits() {
        Money money = Money.fromDecimal("100.00", 2);

        assertEquals(10000, money.minorUnits());
        assertEquals(2, money.scale());
        assertEquals(new BigDecimal("100.00"), money.toDecimal());
        assertTrue(money.isPositive());
        assertFalse(money.isZero());
        assertTrue(Money.zero(2).isZero());
        assertEquals(money, Money.fromDecimal("100", 2));
        assertEquals(money, Money.fromDecimal("100.000", 2));
    }

    @Test
    void rejectsNegativeInvalidPrecisionAndOverflowInput() {
        assertThrows(IllegalArgumentException.class, () -> Money.fromDecimal("-0.01", 2));
        assertThrows(IllegalArgumentException.class, () -> Money.fromDecimal("10.005", 2));
        assertThrows(IllegalArgumentException.class, () -> Money.fromDecimal("ten", 2));
        assertThrows(IllegalArgumentException.class, () -> Money.fromDecimal("  ", 2));
        assertThrows(IllegalArgumentException.class, () -> Money.fromDecimal("92233720368547758.09", 2));
        assertThrows(IllegalArgumentException.class, () -> new Money(0, -1));
        assertThrows(IllegalArgumentException.class, () -> new Money(0, Money.MAX_SCALE + 1));
        assertThrows(IllegalArgumentException.class, () -> new Money(-1, 2));
    }

    @Test
    void arithmeticIsExactAndRequiresMatchingScales() {
        Money a = new Money(500, 2);
        Money b = new Money(125, 2);

        assertEquals(new Money(625, 2), a.plus(b));
        assertEquals(new Money(375, 2), a.minus(b));
        assertEquals(new Money(1500, 2), a.multiply(3));
        assertEquals(Money.zero(2), a.multiply(0));
        assertEquals(new Money(0, 2), a.minus(a));

        assertThrows(IllegalArgumentException.class, () -> a.minus(new Money(501, 2)));
        assertThrows(IllegalArgumentException.class, () -> a.plus(new Money(100, 3)));
        assertThrows(IllegalArgumentException.class, () -> a.minus(new Money(100, 3)));
        assertThrows(IllegalArgumentException.class, () -> a.multiply(-1));
    }

    @Test
    void reportsOverflowInsteadOfWrapping() {
        Money max = new Money(Long.MAX_VALUE, 2);
        assertThrows(ArithmeticException.class, () -> max.plus(new Money(1, 2)));
        assertThrows(ArithmeticException.class, () -> max.multiply(2));
    }
}
