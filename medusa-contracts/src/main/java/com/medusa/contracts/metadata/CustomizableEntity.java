package com.medusa.contracts.metadata;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * A kind of record that administrators may give custom fields.
 *
 * @param key permanent identifier, such as {@code inventory.product}
 * @param label shown to people, such as {@code Product}
 * @param systemFields names the record already uses; no custom field may take one, and setting one
 *     as a custom value is refused
 */
public record CustomizableEntity(String key, String label, Set<String> systemFields) {

    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)+");

    public CustomizableEntity {
        if (key == null || key.length() > 100 || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("A customizable entity key must be lowercase parts joined by dots: " + key);
        }
        if (label == null || label.isBlank() || label.length() > 100) {
            throw new IllegalArgumentException(key + " needs a label of 1 to 100 characters");
        }
        systemFields = systemFields == null ? Set.of() : Set.copyOf(systemFields);
    }
}
