package com.medusa.core.metadata.dto;

import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.contracts.metadata.CustomFieldOption;
import com.medusa.contracts.metadata.CustomFieldType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * What a custom field looks like; {@link CustomFieldDefinition} has the rules. Left-out yes/no
 * values are false and a left-out position is 0.
 */
public record CustomFieldDefinitionRequest(
        @NotNull String label,
        String description,
        @NotNull CustomFieldType type,
        Boolean required,
        Integer position,
        Boolean listColumn,
        Integer maxLength,
        BigDecimal minimum,
        BigDecimal maximum,
        Integer decimalPlaces,
        @Size(max = 100) List<@NotNull @Valid CustomFieldOptionRequest> options) {

    /** @throws IllegalArgumentException with a message for people, if the definition breaks a rule */
    public CustomFieldDefinition toDefinition(String key) {
        return new CustomFieldDefinition(key, label, description, type, Boolean.TRUE.equals(required),
                position == null ? 0 : position, Boolean.TRUE.equals(listColumn), maxLength, minimum, maximum,
                decimalPlaces, options == null ? List.of()
                        : options.stream().map(option -> new CustomFieldOption(option.value(), option.label())).toList());
    }
}
