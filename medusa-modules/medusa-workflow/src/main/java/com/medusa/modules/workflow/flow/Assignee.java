package com.medusa.modules.workflow.flow;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Who may decide a step: a role code or a username, so flows move between installations. */
public record Assignee(@NotNull AssigneeType type, @NotBlank @Size(max = 100) String value) {
}
