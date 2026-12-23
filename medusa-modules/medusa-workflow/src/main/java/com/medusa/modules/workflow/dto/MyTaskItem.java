package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.domain.TaskStatus;
import com.medusa.modules.workflow.flow.Approval;
import com.medusa.modules.workflow.flow.AssigneeType;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** A task with what is being approved, for the caller's task list. */
public record MyTaskItem(UUID id, UUID instanceId, String subjectType, String subjectName, UUID subjectId,
        String reference, Map<String, Object> facts, String definitionName, int round, ApprovalStatus approvalStatus,
        String stepName, Approval approval, AssigneeType assigneeType, String assigneeValue, TaskStatus status,
        String comment, String startedBy, Instant createdAt, Instant finishedAt, Instant dueAt, boolean escalation) {
}
