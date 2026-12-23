package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.flow.FlowStep;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * A new flow, with its first draft.
 *
 * @param key permanent, used to move the flow between installations
 * @param steps the first draft's steps; may be empty
 */
public record DefinitionRequest(
        @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,59}", message = "must be lowercase letters, digits and dashes") String key,
        @NotBlank @Size(max = 100) String name,
        @Size(max = 500) String description,
        @NotBlank @Size(max = 100) String subjectType,
        @Size(max = 20) List<@Valid @NotNull FlowStep> steps) {
}
