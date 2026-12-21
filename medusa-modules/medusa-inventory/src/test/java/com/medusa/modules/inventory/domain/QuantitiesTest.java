package com.medusa.modules.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class QuantitiesTest {

    @Test
    void convertsToTheBaseUnitWithTheStoredScale() {
        assertThat(Quantities.toBase(new BigDecimal("3"), 0, new BigDecimal("12"), 0)).isEqualTo("36.0000");
        assertThat(Quantities.toBase(new BigDecimal("1.5"), 3, new BigDecimal("1000"), 0)).isEqualByComparingTo("1500");
        assertThat(Quantities.toBase(new BigDecimal("0.25"), 2, new BigDecimal("12"), 0)).isEqualByComparingTo("3");
        assertThat(Quantities.toBase(new BigDecimal("250"), 0, new BigDecimal("0.001"), 3)).isEqualByComparingTo("0.25");
    }

    @Test
    void refusesAResultFinerThanTheBaseUnit() {
        assertThatThrownBy(() -> Quantities.toBase(new BigDecimal("0.01"), 2, new BigDecimal("12"), 0))
                .isInstanceOf(QuantityNotAllowedException.class)
                .hasMessageContaining("0.12");
        assertThatThrownBy(() -> Quantities.toBase(new BigDecimal("1"), 0, new BigDecimal("0.5"), 0))
                .isInstanceOf(QuantityNotAllowedException.class);
    }

    @Test
    void refusesAQuantityFinerThanItsOwnUnit() {
        assertThatThrownBy(() -> Quantities.toBase(new BigDecimal("1.5"), 0, new BigDecimal("12"), 0))
                .isInstanceOf(QuantityNotAllowedException.class)
                .hasMessageContaining("0 decimal places");
        assertThat(Quantities.toBase(new BigDecimal("1.50"), 1, BigDecimal.TEN, 0)).isEqualByComparingTo("15");
    }

    @Test
    void refusesZeroNegativeAndTooLargeQuantities() {
        for (String quantity : new String[] {"0", "-1"}) {
            assertThatThrownBy(() -> Quantities.toBase(new BigDecimal(quantity), 0, BigDecimal.ONE, 0))
                    .isInstanceOf(QuantityNotAllowedException.class);
        }
        assertThatThrownBy(() -> Quantities.toBase(new BigDecimal("1E14"), 0, BigDecimal.TEN, 0))
                .isInstanceOf(QuantityNotAllowedException.class)
                .hasMessageContaining("too large");
    }

    @Test
    void trailingZerosDoNotCountAsDecimals() {
        assertThat(Quantities.fits(new BigDecimal("12.0000"), 0)).isTrue();
        assertThat(Quantities.fits(new BigDecimal("12.5"), 0)).isFalse();
        assertThat(Quantities.fits(new BigDecimal("1E+3"), 0)).isTrue();
    }
}
