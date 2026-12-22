package com.medusa.contracts.metadata;

import java.util.regex.Pattern;

/**
 * One choice of a {@link CustomFieldType#CHOICE} field.
 *
 * @param value stored, and never shown; letters, digits, {@code _ . -}
 * @param label shown to people; may change without touching stored values
 */
public record CustomFieldOption(String value, String label) {

    private static final Pattern VALUE = Pattern.compile("[A-Za-z0-9_.-]{1,50}");

    public CustomFieldOption {
        if (value == null || !VALUE.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    "An option value must have 1 to 50 letters, digits, dots, dashes or underscores");
        }
        if (label == null || label.isBlank() || label.strip().length() > 100) {
            throw new IllegalArgumentException("The option " + value + " needs a label of 1 to 100 characters");
        }
        label = label.strip();
    }
}
