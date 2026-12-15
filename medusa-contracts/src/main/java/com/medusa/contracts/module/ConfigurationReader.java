package com.medusa.contracts.module;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

/**
 * Gives modules the current values of their settings. The platform provides the implementation;
 * modules inject this interface. Read a setting when it is needed instead of keeping it, so that
 * changes take effect at once.
 *
 * <p>Every method takes the organization to read for, or null for the instance-wide value.
 */
public interface ConfigurationReader {

    /**
     * The organization's value if one is set, else the instance-wide value, else the default. Empty
     * when there is none of these.
     *
     * @throws IllegalArgumentException if no installed module declares the key
     */
    Optional<String> find(String key, UUID organizationId);

    /** @throws IllegalStateException if the setting has no value */
    default String getString(String key, UUID organizationId) {
        return find(key, organizationId)
                .orElseThrow(() -> new IllegalStateException("The setting " + key + " has no value"));
    }

    /** @throws IllegalStateException if the setting has no value */
    default long getLong(String key, UUID organizationId) {
        return Long.parseLong(getString(key, organizationId));
    }

    /** @throws IllegalStateException if the setting has no value */
    default BigDecimal getDecimal(String key, UUID organizationId) {
        return new BigDecimal(getString(key, organizationId));
    }

    /** @throws IllegalStateException if the setting has no value */
    default boolean getBoolean(String key, UUID organizationId) {
        return Boolean.parseBoolean(getString(key, organizationId));
    }
}
