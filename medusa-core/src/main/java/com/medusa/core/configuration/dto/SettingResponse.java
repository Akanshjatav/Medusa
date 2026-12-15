package com.medusa.core.configuration.dto;

import com.medusa.contracts.module.ConfigurationConstraints;
import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.module.ConfigurationType;
import java.math.BigDecimal;
import java.util.List;

/**
 * A setting and its values. All values are text, whatever the type.
 *
 * @param platformValue value set for the whole instance; null when none is set
 * @param organizationValue value set for the caller's organization; null when none is set
 * @param effectiveValue value that applies to the caller's organization; null when there is none
 */
public record SettingResponse(
        String key,
        String description,
        ConfigurationType type,
        boolean required,
        List<ConfigurationScope> allowedScopes,
        BigDecimal minimum,
        BigDecimal maximum,
        Integer maxLength,
        List<String> allowedValues,
        String defaultValue,
        String platformValue,
        String organizationValue,
        String effectiveValue) {

    public static SettingResponse from(
            ConfigurationDefinition definition,
            String platformValue,
            String organizationValue,
            String effectiveValue) {
        ConfigurationConstraints constraints = definition.constraints();
        return new SettingResponse(
                definition.key(),
                definition.description(),
                definition.type(),
                definition.required(),
                definition.allowedScopes().stream().sorted().toList(),
                constraints.minimum(),
                constraints.maximum(),
                constraints.maxLength(),
                constraints.allowedValues(),
                definition.defaultValue(),
                platformValue,
                organizationValue,
                effectiveValue);
    }
}
