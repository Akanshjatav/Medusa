package com.medusa.contracts.module;

import java.util.regex.Pattern;

/** Checks shared by the definition types. */
final class Definitions {

    /** Lowercase words joined by hyphens, such as {@code medusa-sample}. */
    private static final Pattern MODULE_ID = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");

    /** Two or more lowercase parts joined by dots, such as {@code sample.record.read}. */
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+");

    /** Like {@link #KEY}, but parts may use camel case, such as {@code sample.records.pageSize}. */
    private static final Pattern CONFIGURATION_KEY =
            Pattern.compile("[a-z][A-Za-z0-9-]*(\\.[a-z][A-Za-z0-9-]*)+");

    private static final int MAX_ID = 100;
    private static final int MAX_KEY = 150;

    private Definitions() {
    }

    static void requireModuleId(String value, String field) {
        requireMatch(value, field, MODULE_ID, MAX_ID, "lowercase words joined by hyphens");
    }

    static void requireKey(String value, String field) {
        requireMatch(value, field, KEY, MAX_KEY, "lowercase parts joined by dots");
    }

    static void requireConfigurationKey(String value, String field) {
        requireMatch(value, field, CONFIGURATION_KEY, MAX_KEY, "parts joined by dots, each starting in lowercase");
    }

    static void requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException(field + " must have 1 to " + maxLength + " characters");
        }
    }

    static void requireMatch(String value, String field, Pattern pattern, int maxLength, String expected) {
        if (value == null || value.length() > maxLength || !pattern.matcher(value).matches()) {
            throw new IllegalArgumentException(
                    field + " must be " + expected + ", at most " + maxLength + " characters, but was: " + value);
        }
    }
}
