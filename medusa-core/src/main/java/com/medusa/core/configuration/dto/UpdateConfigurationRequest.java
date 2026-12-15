package com.medusa.core.configuration.dto;

import com.medusa.contracts.module.ConfigurationScope;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

/**
 * @param scope whether to change the values of the whole instance or of the caller's organization
 * @param values new values by key, as text. Null removes the value, so that the next one applies:
 *     the instance-wide value for an organization, and the default for the instance
 */
public record UpdateConfigurationRequest(
        @NotNull ConfigurationScope scope, @NotEmpty @Size(max = 200) Map<String, String> values) {
}
