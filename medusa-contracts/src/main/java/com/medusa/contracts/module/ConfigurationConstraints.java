package com.medusa.contracts.module;

import java.math.BigDecimal;
import java.util.List;

/**
 * Limits on a configuration value. Null or empty means no limit.
 *
 * @param minimum smallest INTEGER or DECIMAL
 * @param maximum largest INTEGER or DECIMAL
 * @param maxLength longest STRING
 * @param allowedValues the only values a STRING may have
 */
public record ConfigurationConstraints(
        BigDecimal minimum, BigDecimal maximum, Integer maxLength, List<String> allowedValues) {

    private static final ConfigurationConstraints NONE =
            new ConfigurationConstraints(null, null, null, List.of());

    public ConfigurationConstraints {
        allowedValues = allowedValues == null ? List.of() : List.copyOf(allowedValues);
        if (minimum != null && maximum != null && minimum.compareTo(maximum) > 0) {
            throw new IllegalArgumentException("minimum must not be greater than maximum");
        }
        if (maxLength != null && maxLength < 1) {
            throw new IllegalArgumentException("maxLength must be at least 1");
        }
    }

    public static ConfigurationConstraints none() {
        return NONE;
    }

    public static ConfigurationConstraints range(long minimum, long maximum) {
        return new ConfigurationConstraints(BigDecimal.valueOf(minimum), BigDecimal.valueOf(maximum), null, null);
    }

    public static ConfigurationConstraints maxLength(int maxLength) {
        return new ConfigurationConstraints(null, null, maxLength, null);
    }

    public static ConfigurationConstraints oneOf(String... allowedValues) {
        return new ConfigurationConstraints(null, null, null, List.of(allowedValues));
    }

    boolean limitsNumbers() {
        return minimum != null || maximum != null;
    }

    boolean limitsText() {
        return maxLength != null || !allowedValues.isEmpty();
    }
}
