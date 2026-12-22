package com.medusa.contracts.metadata;

/**
 * Type of a custom field. Values are stored as JSON: text, dates (ISO, such as {@code 2026-12-22})
 * and choices as strings, numbers as numbers, yes/no as booleans. In Java they are {@link String},
 * {@link java.math.BigDecimal} and {@link Boolean}.
 */
public enum CustomFieldType {
    /** One line, up to {@code maxLength} characters. */
    TEXT,
    /** Several lines, up to {@code maxLength} characters. */
    LONG_TEXT,
    INTEGER,
    /** A number with up to {@code decimalPlaces} decimals. */
    DECIMAL,
    BOOLEAN,
    DATE,
    /** One of the field's options, stored by its value. */
    CHOICE
}
