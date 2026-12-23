package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.domain.Decision;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param comment needed with a rejection, so the person who asked knows why */
public record DecisionRequest(@NotNull Decision decision, @Size(max = 1000) String comment) {
}
