package com.medusa.contracts.metadata;

import java.util.List;
import java.util.function.Predicate;

/**
 * Optional capability of a module: records that may have custom fields. The module stores the
 * values itself, as JSON on the record, and checks them with {@link CustomAttributes}.
 * Implement it as a Spring bean next to the module's {@code PlatformModule}.
 */
public interface CustomizableEntities {

    /** The module that owns the records; its {@code ModuleDescriptor} ID. */
    String moduleId();

    List<CustomizableEntity> entities();

    /**
     * How many records, in all organizations, have a stored value for the field that
     * {@code accepted} refuses. The platform asks before it publishes a changed field, so that
     * no stored value becomes invalid.
     *
     * @param accepted receives a {@link String}, {@link java.math.BigDecimal} or {@link Boolean}
     */
    long countRejected(String entityKey, String fieldKey, Predicate<Object> accepted);
}
