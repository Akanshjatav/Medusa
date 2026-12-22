package com.medusa.core.metadata.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

/**
 * A new field, saved as a draft.
 *
 * @param entity the kind of record, such as {@code inventory.product}
 * @param key permanent; camel case, such as {@code storageTemperature}
 */
public record CreateCustomFieldRequest(
        @NotNull String entity, @NotNull String key, @NotNull @Valid CustomFieldDefinitionRequest definition) {
}
