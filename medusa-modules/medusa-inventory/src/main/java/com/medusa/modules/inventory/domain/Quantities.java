package com.medusa.modules.inventory.domain;

import java.math.BigDecimal;

/**
 * Quantity rules shared by the catalog and, from Phase 4, by stock commands. Quantities are
 * {@link BigDecimal} and stored as {@code NUMERIC(19,4)}. Nothing here rounds: a quantity or factor
 * finer than its unit allows is refused, never adjusted.
 */
public final class Quantities {

    /** Decimal places of every stored quantity and factor. */
    public static final int SCALE = 4;

    /** Most decimal places a unit may allow. */
    public static final int MAX_DECIMAL_PLACES = SCALE;

    /** Largest stored value: NUMERIC(19,4) leaves 15 digits before the decimal point. */
    public static final BigDecimal LIMIT = new BigDecimal("1E15");

    private Quantities() {
    }

    /** @return true if {@code value} has no more than {@code decimalPlaces} significant decimals */
    public static boolean fits(BigDecimal value, int decimalPlaces) {
        return value.stripTrailingZeros().scale() <= decimalPlaces;
    }

    /**
     * Converts a quantity entered in another unit to the product's base unit.
     *
     * @param quantity as entered, at most {@code enteredDecimalPlaces} decimals
     * @param factor base units in one entered unit
     * @return the base quantity with scale {@link #SCALE}
     * @throws QuantityNotAllowedException if the quantity is not positive, is finer than its unit,
     *     would be finer than the base unit allows, or is too large to store
     */
    public static BigDecimal toBase(
            BigDecimal quantity, int enteredDecimalPlaces, BigDecimal factor, int baseDecimalPlaces) {
        if (quantity.signum() <= 0) {
            throw new QuantityNotAllowedException("The quantity must be greater than zero.");
        }
        if (!fits(quantity, enteredDecimalPlaces)) {
            throw new QuantityNotAllowedException(
                    "The quantity has more than " + enteredDecimalPlaces + " decimal places for its unit.");
        }
        BigDecimal base = quantity.multiply(factor);
        if (!fits(base, baseDecimalPlaces)) {
            throw new QuantityNotAllowedException(
                    "The quantity would be " + base.stripTrailingZeros().toPlainString()
                            + " in the base unit, which allows " + baseDecimalPlaces + " decimal places.");
        }
        if (base.compareTo(LIMIT) >= 0) {
            throw new QuantityNotAllowedException("The quantity is too large.");
        }
        return base.setScale(SCALE);
    }
}
