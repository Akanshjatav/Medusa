package com.medusa.contracts.metadata;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A custom field of a record, such as a product, as administrators define it. It checks itself
 * when it is made, and checks values with {@link #check(Object)}. Messages can be shown to people.
 *
 * @param key permanent identifier, unique for the record type; camel case, such as {@code colour}
 * @param label shown to people
 * @param description help text; null for none
 * @param required whether a record needs a value when it is created or changed
 * @param position order on forms and in lists, smallest first
 * @param listColumn whether lists show it as a column unless a user chooses otherwise
 * @param maxLength longest text, for {@code TEXT} (up to 500) and {@code LONG_TEXT} (up to 4000) only
 * @param minimum smallest number, for {@code INTEGER} and {@code DECIMAL} only; null for none
 * @param maximum largest number, for {@code INTEGER} and {@code DECIMAL} only; null for none
 * @param decimalPlaces 0 to 4, for {@code DECIMAL} only
 * @param options 1 to 100 choices, for {@code CHOICE} only; empty for the other types
 */
public record CustomFieldDefinition(
        String key,
        String label,
        String description,
        CustomFieldType type,
        boolean required,
        int position,
        boolean listColumn,
        Integer maxLength,
        BigDecimal minimum,
        BigDecimal maximum,
        Integer decimalPlaces,
        List<CustomFieldOption> options) {

    private static final Pattern KEY = Pattern.compile("[a-z][A-Za-z0-9]{0,49}");
    /** Numbers have at most 15 digits before the decimal point. */
    private static final BigDecimal LIMIT = new BigDecimal("1E15");

    public CustomFieldDefinition {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("The key must start with a lowercase letter and have only letters"
                    + " and digits, at most 50, such as storageTemperature");
        }
        if (label == null || label.isBlank() || label.strip().length() > 100) {
            throw new IllegalArgumentException("The label must have 1 to 100 characters");
        }
        label = label.strip();
        description = description == null || description.isBlank() ? null : description.strip();
        if (description != null && description.length() > 500) {
            throw new IllegalArgumentException("The description must have at most 500 characters");
        }
        Objects.requireNonNull(type, "type");
        if (position < 0 || position > 9999) {
            throw new IllegalArgumentException("The position must be 0 to 9999");
        }
        options = options == null ? List.of() : List.copyOf(options);

        boolean text = type == CustomFieldType.TEXT || type == CustomFieldType.LONG_TEXT;
        boolean number = type == CustomFieldType.INTEGER || type == CustomFieldType.DECIMAL;
        if (text) {
            int most = type == CustomFieldType.TEXT ? 500 : 4000;
            if (maxLength == null || maxLength < 1 || maxLength > most) {
                throw new IllegalArgumentException("The longest text must be 1 to " + most + " characters");
            }
        } else if (maxLength != null) {
            throw new IllegalArgumentException("Only text fields have a longest text");
        }
        if (type == CustomFieldType.DECIMAL) {
            if (decimalPlaces == null || decimalPlaces < 0 || decimalPlaces > 4) {
                throw new IllegalArgumentException("A decimal number needs 0 to 4 decimal places");
            }
        } else if (decimalPlaces != null) {
            throw new IllegalArgumentException("Only decimal numbers have decimal places");
        }
        if (number) {
            int places = type == CustomFieldType.INTEGER ? 0 : decimalPlaces;
            minimum = limit(minimum, "smallest", places);
            maximum = limit(maximum, "largest", places);
            if (minimum != null && maximum != null && minimum.compareTo(maximum) > 0) {
                throw new IllegalArgumentException("The smallest number must not be above the largest");
            }
        } else if (minimum != null || maximum != null) {
            throw new IllegalArgumentException("Only numbers have a smallest or largest value");
        }
        if (type == CustomFieldType.CHOICE) {
            if (options.isEmpty() || options.size() > 100) {
                throw new IllegalArgumentException("A drop-down list needs 1 to 100 options");
            }
            Set<String> values = new HashSet<>();
            for (CustomFieldOption option : options) {
                if (!values.add(option.value())) {
                    throw new IllegalArgumentException("The option value " + option.value() + " is used twice");
                }
            }
        } else if (!options.isEmpty()) {
            throw new IllegalArgumentException("Only drop-down lists have options");
        }
    }

    /**
     * Checks a value and gives it in its stored form.
     *
     * @param value a {@link String}, {@link Number} or {@link Boolean} as it came in; null or blank
     *     text means no value
     * @return the value to store, or null for no value
     * @throws IllegalArgumentException if the value does not fit; the message names the label
     */
    public Object check(Object value) {
        if (value == null || value instanceof String text && text.isBlank()) {
            return null;
        }
        return switch (type) {
            case TEXT, LONG_TEXT -> {
                String text = text(value).strip();
                if (text.length() > maxLength) {
                    throw problem("must have at most " + maxLength + " characters");
                }
                yield text;
            }
            case INTEGER, DECIMAL -> number(value);
            case BOOLEAN -> {
                if (!(value instanceof Boolean yes)) {
                    throw problem("must be yes or no");
                }
                yield yes;
            }
            case DATE -> {
                try {
                    LocalDate date = LocalDate.parse(text(value).strip());
                    if (date.getYear() < 1 || date.getYear() > 9999) {
                        throw problem("must be a date between the years 1 and 9999");
                    }
                    yield date.toString();
                } catch (DateTimeParseException exception) {
                    throw problem("must be a date such as 2026-12-31");
                }
            }
            case CHOICE -> {
                String choice = text(value).strip();
                if (options.stream().noneMatch(option -> option.value().equals(choice))) {
                    throw problem("must be one of its options");
                }
                yield choice;
            }
        };
    }

    /** Whether a stored value is valid as it is, without any change: what publishing a new version needs. */
    public boolean accepts(Object stored) {
        try {
            Object checked = check(stored);
            return checked != null && (checked instanceof BigDecimal number
                    ? stored instanceof BigDecimal old && number.compareTo(old) == 0
                    : checked.equals(stored));
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    private String text(Object value) {
        if (!(value instanceof String text)) {
            throw problem("must be text");
        }
        return text;
    }

    private BigDecimal number(Object value) {
        BigDecimal number;
        try {
            // A double is read from its shortest form, so 0.1 stays 0.1.
            number = value instanceof Number given ? new BigDecimal(given.toString())
                    : new BigDecimal(text(value).strip());
        } catch (NumberFormatException exception) {
            throw problem("must be a number");
        }
        int places = type == CustomFieldType.INTEGER ? 0 : decimalPlaces;
        if (number.stripTrailingZeros().scale() > places) {
            throw problem(places == 0 ? "must be a whole number" : "must have at most " + places + " decimal places");
        }
        if (number.abs().compareTo(LIMIT) >= 0) {
            throw problem("is too large");
        }
        if (minimum != null && number.compareTo(minimum) < 0) {
            throw problem("must be at least " + minimum.toPlainString());
        }
        if (maximum != null && number.compareTo(maximum) > 0) {
            throw problem("must be at most " + maximum.toPlainString());
        }
        return normal(number);
    }

    private static BigDecimal limit(BigDecimal value, String which, int places) {
        if (value == null) {
            return null;
        }
        if (value.stripTrailingZeros().scale() > places || value.abs().compareTo(LIMIT) >= 0) {
            throw new IllegalArgumentException("The " + which + " number does not fit the field");
        }
        return normal(value);
    }

    /** 5.00 and 5 are stored alike, never as 5E+0. */
    private static BigDecimal normal(BigDecimal number) {
        BigDecimal stripped = number.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    private IllegalArgumentException problem(String text) {
        return new IllegalArgumentException(label + " " + text + ".");
    }
}
