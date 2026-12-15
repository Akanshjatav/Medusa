package com.medusa.contracts.module;

import java.math.BigDecimal;
import java.util.Set;

/**
 * A setting that administrators can change.
 *
 * @param key permanent identifier, such as {@code sample.records.pageSize}
 * @param description what the setting does
 * @param type type of the value
 * @param defaultValue value used until one is set, as text; null when there is none
 * @param required whether the module needs a value. An administrator must set one if there is no
 *     default
 * @param allowedScopes where the value can be set; always includes {@link ConfigurationScope#PLATFORM}
 * @param constraints limits on the value
 */
public record ConfigurationDefinition(
        String key,
        String description,
        ConfigurationType type,
        String defaultValue,
        boolean required,
        Set<ConfigurationScope> allowedScopes,
        ConfigurationConstraints constraints) {

    public ConfigurationDefinition {
        Definitions.requireConfigurationKey(key, "configuration key");
        Definitions.requireText(description, "configuration description", 500);
        if (type == null || allowedScopes == null || constraints == null) {
            throw new IllegalArgumentException(key + " must have a type, allowed scopes and constraints");
        }
        allowedScopes = Set.copyOf(allowedScopes);
        if (!allowedScopes.contains(ConfigurationScope.PLATFORM)) {
            throw new IllegalArgumentException(key + " must allow the PLATFORM scope");
        }
        boolean numeric = type == ConfigurationType.INTEGER || type == ConfigurationType.DECIMAL;
        if (constraints.limitsNumbers() && !numeric
                || constraints.limitsText() && type != ConfigurationType.STRING) {
            throw new IllegalArgumentException(key + " has constraints that do not apply to " + type);
        }
        if (defaultValue != null) {
            check(key, type, constraints, defaultValue);
        }
    }

    /**
     * Checks a value against the type and constraints.
     *
     * @throws IllegalArgumentException if the value is not acceptable; the message says why and can
     *     be shown to an administrator
     */
    public void check(String value) {
        check(key, type, constraints, value);
    }

    private static void check(
            String key, ConfigurationType type, ConfigurationConstraints constraints, String value) {
        if (value == null) {
            throw new IllegalArgumentException(key + " must have a value");
        }
        Object parsed;
        try {
            parsed = type.parse(value);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException(key + " must be of type " + type, exception);
        }
        if (constraints.limitsNumbers()) {
            BigDecimal number = new BigDecimal(parsed.toString());
            if (constraints.minimum() != null && number.compareTo(constraints.minimum()) < 0) {
                throw new IllegalArgumentException(key + " must be at least " + constraints.minimum());
            }
            if (constraints.maximum() != null && number.compareTo(constraints.maximum()) > 0) {
                throw new IllegalArgumentException(key + " must be at most " + constraints.maximum());
            }
        }
        if (constraints.maxLength() != null && value.length() > constraints.maxLength()) {
            throw new IllegalArgumentException(
                    key + " must have at most " + constraints.maxLength() + " characters");
        }
        if (!constraints.allowedValues().isEmpty() && !constraints.allowedValues().contains(value)) {
            throw new IllegalArgumentException(key + " must be one of " + constraints.allowedValues());
        }
    }
}
