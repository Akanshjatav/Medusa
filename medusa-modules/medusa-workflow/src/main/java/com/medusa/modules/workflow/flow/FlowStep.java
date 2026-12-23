package com.medusa.modules.workflow.flow;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * One step of a flow. Steps run in their order; a step whose condition does not hold is skipped.
 *
 * @param key permanent within the flow, such as {@code manager}
 * @param condition null when the step always applies
 * @param deadline null when its tasks may wait as long as it takes
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FlowStep(
        @NotBlank @Pattern(regexp = "[a-z0-9][a-z0-9-]{0,39}", message = "must be lowercase letters, digits and dashes") String key,
        @NotBlank @Size(max = 100) String name,
        @NotNull Approval approval,
        @NotEmpty @Size(max = 10) List<@Valid @NotNull Assignee> assignees,
        Condition condition,
        @Valid Deadline deadline) {
}
