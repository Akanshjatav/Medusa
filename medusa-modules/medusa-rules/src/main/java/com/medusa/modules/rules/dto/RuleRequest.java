package com.medusa.modules.rules.dto;

import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.condition.Condition;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * A new rule, switched off. Its key and point never change.
 *
 * @param priority 1 is checked first; active rules at a point have different priorities
 * @param condition null when the rule always matches
 * @param role the role code a {@link RuleActionType#REQUIRE_ROLE} rule asks for; null otherwise
 */
public record RuleRequest(
        @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,59}", message = "must be lowercase letters, digits and dashes") String key,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description,
        @NotBlank @Size(max = 100) String point,
        @NotNull @Min(1) @Max(1000) Integer priority,
        Condition condition,
        @NotNull RuleActionType action,
        @Size(max = 100) String role,
        @NotBlank @Size(max = 300) String message) {
}
