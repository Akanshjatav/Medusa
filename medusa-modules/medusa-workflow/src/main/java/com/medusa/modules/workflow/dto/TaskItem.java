package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.domain.TaskStatus;
import com.medusa.modules.workflow.flow.AssigneeType;
import java.time.Instant;
import java.util.UUID;

/**
 * @param dueAt null when the step has no due time
 * @param escalation whether it was made when the step was escalated
 * @param canDecide whether the caller may approve or reject it now
 */
public record TaskItem(UUID id, AssigneeType assigneeType, String assigneeValue, TaskStatus status,
        String decidedBy, String comment, Instant createdAt, Instant finishedAt, Instant dueAt, boolean escalation,
        boolean canDecide) {
}
