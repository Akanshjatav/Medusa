package com.medusa.contracts.metadata;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks custom values against the published fields. The platform provides it; modules inject it.
 * Fields that are not published (drafts, retired fields) are invisible here, but their stored
 * values are kept, so restoring a field brings its values back.
 */
public interface CustomAttributes {

    /** The published fields, ordered by position, then key. */
    List<CustomFieldDefinition> published(String entityKey);

    /**
     * The values to store after a create or change. Published fields get the submitted values, all
     * of them at once: a published field missing from {@code submitted} has no value afterwards.
     * Stored values of other fields stay. Call it inside the transaction that saves the record:
     * publishing waits for it, so the fields cannot change meanwhile.
     *
     * @param stored the record's values so far; empty for a new record
     * @param submitted field keys and values as they came in
     * @throws InvalidCustomAttributesException if a value does not fit, a required field has none, or
     *     a key is not a published field
     */
    Map<String, Object> apply(String entityKey, Map<String, Object> stored, Map<String, Object> submitted);

    /** The stored values of published fields, in their order: what a record shows. */
    static Map<String, Object> visible(List<CustomFieldDefinition> published, Map<String, Object> stored) {
        Map<String, Object> visible = new LinkedHashMap<>();
        for (CustomFieldDefinition field : published) {
            Object value = stored.get(field.key());
            if (value != null) {
                visible.put(field.key(), value);
            }
        }
        return visible;
    }
}
