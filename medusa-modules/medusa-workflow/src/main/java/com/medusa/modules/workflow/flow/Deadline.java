package com.medusa.modules.workflow.flow;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * How long a step's tasks may wait.
 *
 * @param hours from when the step starts
 * @param escalateTo needed with {@link OverdueAction#ESCALATE}, and only then
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Deadline(@NotNull @Min(1) @Max(720) Integer hours, @NotNull OverdueAction action,
        @Valid Assignee escalateTo) {
}
