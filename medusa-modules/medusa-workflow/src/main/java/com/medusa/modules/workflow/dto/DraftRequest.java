package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.flow.FlowStep;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The draft's steps, replacing what it had. */
public record DraftRequest(@NotNull @Size(max = 20) List<@Valid @NotNull FlowStep> steps) {
}
