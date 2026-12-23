package com.medusa.modules.workflow.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.dto.DecisionRequest;
import com.medusa.modules.workflow.dto.InstanceListItem;
import com.medusa.modules.workflow.dto.InstanceResponse;
import com.medusa.modules.workflow.dto.MyTaskItem;
import com.medusa.modules.workflow.dto.PageResponse;
import com.medusa.modules.workflow.service.TaskService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workflow")
@RequiresActiveModule(WorkflowModule.ID)
public class WorkflowTaskController {

    private final TaskService tasks;

    WorkflowTaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    /** The caller's open tasks, or with {@code decided=true} the ones they decided. Needs no permission. */
    @GetMapping("/tasks")
    public PageResponse<MyTaskItem> mine(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "false") boolean decided) {
        return tasks.mine(user, page, size, decided);
    }

    /** Approves or rejects. Sending the same decision again returns the approval unchanged. */
    @PostMapping("/tasks/{id}/decision")
    public InstanceResponse decide(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody DecisionRequest request) {
        return tasks.decide(user, id, request);
    }

    @GetMapping("/instances")
    public PageResponse<InstanceListItem> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String subjectType,
            @RequestParam(required = false) UUID subjectId,
            @RequestParam(required = false) ApprovalStatus status) {
        return tasks.list(user, page, size, subjectType, subjectId, status);
    }

    /** With its steps, tasks and history. */
    /** The record's latest approval the caller may read; 204 when there is none. */
    @GetMapping("/approvals")
    public org.springframework.http.ResponseEntity<InstanceResponse> latest(
            @AuthenticationPrincipal AuthenticatedUser user, @RequestParam String subjectType,
            @RequestParam UUID subjectId) {
        return tasks.latest(user, subjectType, subjectId).map(org.springframework.http.ResponseEntity::ok)
                .orElseGet(() -> org.springframework.http.ResponseEntity.noContent().build());
    }

    @GetMapping("/instances/{id}")
    public InstanceResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return tasks.get(user, id);
    }
}
