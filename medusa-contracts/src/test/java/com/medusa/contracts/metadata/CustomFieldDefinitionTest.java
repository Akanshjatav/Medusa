package com.medusa.contracts.metadata;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

class CustomFieldDefinitionTest {

    private static CustomFieldDefinition field(CustomFieldType type, Integer maxLength, String minimum,
            String maximum, Integer places, List<CustomFieldOption> options) {
        return new CustomFieldDefinition("colour", " Colour ", " ", type, false, 0, true, maxLength,
                minimum == null ? null : new BigDecimal(minimum), maximum == null ? null : new BigDecimal(maximum),
                places, options);
    }

    @Test
    void aDefinitionChecksItself() {
        CustomFieldDefinition text = field(CustomFieldType.TEXT, 20, null, null, null, null);
        assertThat(text.label()).isEqualTo("Colour");
        assertThat(text.description()).isNull();
        assertThat(text.options()).isEmpty();
        for (String key : List.of("Colour", "1st", "colour_name", "a".repeat(51), "")) {
            assertThatThrownBy(() -> new CustomFieldDefinition(key, "X", null, CustomFieldType.BOOLEAN, false, 0,
                    false, null, null, null, null, null)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> field(CustomFieldType.TEXT, null, null, null, null, null))
                .hasMessageContaining("1 to 500");
        assertThatThrownBy(() -> field(CustomFieldType.LONG_TEXT, 4001, null, null, null, null))
                .hasMessageContaining("1 to 4000");
        assertThatThrownBy(() -> field(CustomFieldType.BOOLEAN, 5, null, null, null, null))
                .hasMessageContaining("Only text");
        assertThatThrownBy(() -> field(CustomFieldType.DECIMAL, null, null, null, 5, null))
                .hasMessageContaining("0 to 4");
        assertThatThrownBy(() -> field(CustomFieldType.INTEGER, null, "1.5", null, null, null))
                .hasMessageContaining("does not fit");
        assertThatThrownBy(() -> field(CustomFieldType.INTEGER, null, "5", "1", null, null))
                .hasMessageContaining("not be above");
        assertThatThrownBy(() -> field(CustomFieldType.DATE, null, "1", null, null, null))
                .hasMessageContaining("Only numbers");
        assertThatThrownBy(() -> field(CustomFieldType.CHOICE, null, null, null, null, List.of()))
                .hasMessageContaining("1 to 100 options");
        CustomFieldOption red = new CustomFieldOption("red", "Red");
        assertThatThrownBy(() -> field(CustomFieldType.CHOICE, null, null, null, null, List.of(red, red)))
                .hasMessageContaining("used twice");
        assertThatThrownBy(() -> field(CustomFieldType.TEXT, 5, null, null, null, List.of(red)))
                .hasMessageContaining("Only drop-down");
        assertThatThrownBy(() -> new CustomFieldOption("red green", "x")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void valuesAreCheckedAndStoredInOneForm() {
        CustomFieldDefinition text = field(CustomFieldType.TEXT, 5, null, null, null, null);
        assertThat(text.check(" red ")).isEqualTo("red");
        assertThat(text.check(" ")).isNull();
        assertThat(text.check(null)).isNull();
        assertThatThrownBy(() -> text.check("purple")).hasMessage("Colour must have at most 5 characters.");
        assertThatThrownBy(() -> text.check(5)).hasMessage("Colour must be text.");

        CustomFieldDefinition decimal = field(CustomFieldType.DECIMAL, null, "-1", "100", 2, null);
        assertThat(decimal.check("12.50")).isEqualTo(new BigDecimal("12.5"));
        assertThat(decimal.check(0.1)).isEqualTo(new BigDecimal("0.1"));
        assertThat(decimal.check(100)).isEqualTo(new BigDecimal("100"));
        assertThat(decimal.check("100.00").toString()).isEqualTo("100");
        assertThatThrownBy(() -> decimal.check("1.005")).hasMessageContaining("at most 2 decimal places");
        assertThatThrownBy(() -> decimal.check("101")).hasMessageContaining("at most 100");
        assertThatThrownBy(() -> decimal.check("-2")).hasMessageContaining("at least -1");
        assertThatThrownBy(() -> decimal.check("abc")).hasMessageContaining("must be a number");
        assertThatThrownBy(() -> field(CustomFieldType.INTEGER, null, null, null, null, null).check("1.5"))
                .hasMessageContaining("whole number");
        assertThatThrownBy(() -> field(CustomFieldType.INTEGER, null, null, null, null, null).check("1E16"))
                .hasMessageContaining("too large");

        CustomFieldDefinition yes = field(CustomFieldType.BOOLEAN, null, null, null, null, null);
        assertThat(yes.check(false)).isEqualTo(false);
        assertThatThrownBy(() -> yes.check("true")).hasMessageContaining("yes or no");

        CustomFieldDefinition date = field(CustomFieldType.DATE, null, null, null, null, null);
        assertThat(date.check("2026-12-22")).isEqualTo("2026-12-22");
        assertThatThrownBy(() -> date.check("22/12/2026")).hasMessageContaining("such as 2026-12-31");

        CustomFieldDefinition choice = field(CustomFieldType.CHOICE, null, null, null, null,
                List.of(new CustomFieldOption("red", "Red"), new CustomFieldOption("blue", "Blue")));
        assertThat(choice.check("blue")).isEqualTo("blue");
        assertThatThrownBy(() -> choice.check("Blue")).hasMessageContaining("one of its options");
    }

    @Test
    void onlyAStoredValueThatNeedsNoChangeIsAccepted() {
        CustomFieldDefinition integer = field(CustomFieldType.INTEGER, null, null, "10", null, null);
        assertThat(integer.accepts(new BigDecimal("7"))).isTrue();
        assertThat(integer.accepts("7")).isFalse();
        assertThat(integer.accepts(new BigDecimal("11"))).isFalse();
        CustomFieldDefinition text = field(CustomFieldType.TEXT, 3, null, null, null, null);
        assertThat(text.accepts("red")).isTrue();
        assertThat(text.accepts(" red")).isFalse();
        assertThat(text.accepts("blue")).isFalse();
        assertThat(text.accepts(true)).isFalse();
    }
}
