package com.medusa.modules.workflow.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.contracts.security.Directory;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.domain.Decision;
import com.medusa.modules.workflow.domain.HistoryEvent;
import com.medusa.modules.workflow.domain.StepState;
import com.medusa.modules.workflow.domain.TaskStatus;
import com.medusa.modules.workflow.dto.DecisionRequest;
import com.medusa.modules.workflow.dto.HistoryItem;
import com.medusa.modules.workflow.dto.InstanceListItem;
import com.medusa.modules.workflow.dto.InstanceResponse;
import com.medusa.modules.workflow.dto.MyTaskItem;
import com.medusa.modules.workflow.dto.PageResponse;
import com.medusa.modules.workflow.dto.StepItem;
import com.medusa.modules.workflow.dto.TaskItem;
import com.medusa.modules.workflow.entity.WorkflowDefinition;
import com.medusa.modules.workflow.entity.WorkflowHistoryEntry;
import com.medusa.modules.workflow.entity.WorkflowInstance;
import com.medusa.modules.workflow.entity.WorkflowTask;
import com.medusa.modules.workflow.flow.AssigneeType;
import com.medusa.modules.workflow.flow.FlowStep;
import com.medusa.modules.workflow.repository.WorkflowDefinitionRepository;
import com.medusa.modules.workflow.repository.WorkflowHistoryRepository;
import com.medusa.modules.workflow.repository.WorkflowInstanceRepository;
import com.medusa.modules.workflow.repository.WorkflowTaskRepository;
import com.medusa.modules.workflow.repository.WorkflowVersionRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * People's tasks and the approvals they belong to (decision 50). A task is decided by the person it
 * names, or by someone with the role it names; never by the person who asked for the approval, and
 * by one person at most once per step. Decisions on an approval are made one at a time under its
 * lock. Sending the same decision again returns the approval unchanged, so a retry is safe.
 */
@Service
public class TaskService {

    private final WorkflowInstanceRepository instances;
    private final WorkflowTaskRepository tasks;
    private final WorkflowHistoryRepository history;
    private final WorkflowDefinitionRepository definitions;
    private final WorkflowVersionRepository versions;
    private final ApprovalEngine engine;
    private final Subjects subjects;
    private final Directory directory;
    private final Clock clock;

    TaskService(WorkflowInstanceRepository instances, WorkflowTaskRepository tasks, WorkflowHistoryRepository history,
            WorkflowDefinitionRepository definitions, WorkflowVersionRepository versions, ApprovalEngine engine,
            Subjects subjects, Directory directory, Clock clock) {
        this.instances = instances;
        this.tasks = tasks;
        this.history = history;
        this.definitions = definitions;
        this.versions = versions;
        this.engine = engine;
        this.subjects = subjects;
        this.directory = directory;
        this.clock = clock;
    }

    /**
     * The caller's tasks: open ones they can decide now, newest first; or, with {@code decided}, the
     * ones they decided.
     */
    @Transactional(readOnly = true)
    public PageResponse<MyTaskItem> mine(AuthenticatedUser caller, int page, int size, boolean decided) {
        PageRequest paging = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, decided ? "finishedAt" : "createdAt"));
        Page<WorkflowTask> found;
        if (decided) {
            found = tasks.findByOrganizationIdAndDecidedBy(caller.organizationId(), caller.id(), paging);
        } else {
            Set<String> roles = new HashSet<>(directory.roleCodes(caller.id()));
            roles.add("");
            found = tasks.open(caller.organizationId(), caller.id(), caller.username(), roles, paging);
        }
        Map<UUID, WorkflowInstance> its = instances.findByIdIn(found.map(WorkflowTask::getInstanceId).toSet())
                .stream().collect(Collectors.toMap(WorkflowInstance::getId, Function.identity()));
        Map<UUID, String> names = directory.usernames(its.values().stream().map(WorkflowInstance::getStartedBy)
                .collect(Collectors.toSet()));
        Map<UUID, String> flows = new java.util.HashMap<>();
        Map<UUID, List<FlowStep>> steps = new java.util.HashMap<>();
        return PageResponse.from(found, task -> {
            WorkflowInstance instance = its.get(task.getInstanceId());
            String flow = flows.computeIfAbsent(instance.getDefinitionId(), id -> definitions
                    .findByIdAndOrganizationId(id, caller.organizationId()).map(WorkflowDefinition::getName).orElse(""));
            FlowStep step = steps.computeIfAbsent(instance.getVersionId(), id -> engine.steps(instance))
                    .get(task.getStepIndex());
            return new MyTaskItem(task.getId(), instance.getId(), instance.getSubjectType(),
                    subjectName(instance.getSubjectType()), instance.getSubjectId(), instance.getReference(),
                    instance.getFacts(), flow, instance.getRound(), instance.getStatus(), task.getStepName(),
                    step.approval(), task.getAssigneeType(), task.getAssigneeValue(), task.getStatus(),
                    task.getComment(), names.get(instance.getStartedBy()), task.getCreatedAt(), task.getFinishedAt(),
                    task.getDueAt(), task.isEscalation());
        });
    }

    @PreAuthorize("hasAuthority('" + WorkflowModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<InstanceListItem> list(AuthenticatedUser caller, int page, int size, String subjectType,
            UUID subjectId, ApprovalStatus status) {
        Page<WorkflowInstance> found = instances.search(caller.organizationId(), subjectType, subjectId, status,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "startedAt", "round")));
        Map<UUID, String> names = directory.usernames(found.map(WorkflowInstance::getStartedBy).toSet());
        Map<UUID, WorkflowDefinition> flows = new java.util.HashMap<>();
        Map<UUID, List<FlowStep>> steps = new java.util.HashMap<>();
        return PageResponse.from(found, instance -> {
            WorkflowDefinition flow = flows.computeIfAbsent(instance.getDefinitionId(),
                    id -> definitions.findByIdAndOrganizationId(id, caller.organizationId()).orElseThrow());
            String current = instance.getCurrentStep() == null ? null : steps
                    .computeIfAbsent(instance.getVersionId(), id -> engine.steps(instance))
                    .get(instance.getCurrentStep()).name();
            return new InstanceListItem(instance.getId(), instance.getSubjectType(),
                    subjectName(instance.getSubjectType()), instance.getSubjectId(), instance.getReference(),
                    flow.getKey(), flow.getName(), versions.findById(instance.getVersionId()).orElseThrow().getNumber(),
                    instance.getRound(), instance.getStatus(), current, names.get(instance.getStartedBy()),
                    instance.getStartedAt(), instance.getFinishedAt());
        });
    }

    /** For people with the read permission, and for anyone who asked for the approval or has a task in it. */
    @Transactional(readOnly = true)
    public InstanceResponse get(AuthenticatedUser caller, UUID id) {
        WorkflowInstance instance = instances.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(TaskService::notFound);
        Set<String> roles = directory.roleCodes(caller.id());
        List<WorkflowTask> its = tasks.findByInstanceIdOrderByStepIndexAscCreatedAtAscIdAsc(instance.getId());
        if (!canRead() && !caller.id().equals(instance.getStartedBy())
                && its.stream().noneMatch(task -> assigned(task, caller, roles))) {
            throw notFound();
        }
        return response(caller, instance, its, roles);
    }

    /** The record's latest approval, when there is one the caller may read. */
    @Transactional(readOnly = true)
    public Optional<InstanceResponse> latest(AuthenticatedUser caller, String subjectType, UUID subjectId) {
        return instances.findFirstByOrganizationIdAndSubjectTypeAndSubjectIdOrderByRoundDesc(caller.organizationId(),
                subjectType, subjectId).flatMap(instance -> {
                    try {
                        return Optional.of(get(caller, instance.getId()));
                    } catch (ResponseStatusException e) {
                        return Optional.empty();
                    }
                });
    }

    @Transactional
    public InstanceResponse decide(AuthenticatedUser caller, UUID taskId, DecisionRequest request) {
        UUID organizationId = caller.organizationId();
        UUID instanceId = tasks.instanceOf(taskId, organizationId).orElseThrow(TaskService::notFound);
        WorkflowInstance instance = instances.lockByIdAndOrganizationId(instanceId, organizationId)
                .orElseThrow(TaskService::notFound);
        WorkflowTask task = tasks.findByIdAndOrganizationId(taskId, organizationId).orElseThrow(TaskService::notFound);
        Set<String> roles = directory.roleCodes(caller.id());
        TaskStatus wanted = request.decision() == Decision.APPROVE ? TaskStatus.APPROVED : TaskStatus.REJECTED;
        if (task.getStatus() != TaskStatus.OPEN) {
            if (caller.id().equals(task.getDecidedBy()) && task.getStatus() == wanted) {
                return response(caller, instance, tasks.findByInstanceIdOrderByStepIndexAscCreatedAtAscIdAsc(instanceId),
                        roles);
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, task.getStatus() == TaskStatus.CLOSED
                    ? "The task is no longer needed: its step or the approval was decided."
                    : "The task was already decided.");
        }
        if (!assigned(task, caller, roles)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "The task is not yours to decide.");
        }
        if (caller.id().equals(instance.getStartedBy())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "You asked for this approval, so someone else decides it.");
        }
        if (!task.isEscalation()
                && tasks.existsByInstanceIdAndStepIndexAndDecidedByAndEscalationFalse(instanceId, task.getStepIndex(),
                        caller.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "You already decided this step; its other tasks need other people.");
        }
        String comment = request.comment() == null || request.comment().isBlank() ? null : request.comment().strip();
        if (wanted == TaskStatus.REJECTED) {
            if (comment == null) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "Say why the approval is rejected.");
            }
            engine.reject(instance, task, caller, comment, clock.instant());
        } else {
            engine.approve(instance, engine.steps(instance), task, caller, comment, clock.instant());
        }
        return response(caller, instance, tasks.findByInstanceIdOrderByStepIndexAscCreatedAtAscIdAsc(instanceId), roles);
    }

    private InstanceResponse response(AuthenticatedUser caller, WorkflowInstance instance, List<WorkflowTask> its,
            Set<String> roles) {
        List<FlowStep> steps = engine.steps(instance);
        List<WorkflowHistoryEntry> events = history.findByInstanceIdOrderBySequence(instance.getId());
        Map<UUID, String> names = directory.usernames(Stream.concat(Stream.concat(
                events.stream().map(WorkflowHistoryEntry::getActorId), its.stream().map(WorkflowTask::getDecidedBy)),
                Stream.of(instance.getStartedBy())).filter(Objects::nonNull).collect(Collectors.toSet()));
        Set<String> skipped = keys(events, HistoryEvent.STEP_SKIPPED);
        Set<String> approved = keys(events, HistoryEvent.STEP_APPROVED);
        Set<Integer> decidedByCaller = its.stream()
                .filter(task -> caller.id().equals(task.getDecidedBy()) && !task.isEscalation())
                .map(WorkflowTask::getStepIndex).collect(Collectors.toSet());
        boolean mayDecide = instance.getStatus() == ApprovalStatus.RUNNING && !caller.id().equals(instance.getStartedBy());
        List<StepItem> items = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            FlowStep step = steps.get(i);
            int index = i;
            List<TaskItem> stepTasks = its.stream().filter(task -> task.getStepIndex() == index)
                    .map(task -> new TaskItem(task.getId(), task.getAssigneeType(), task.getAssigneeValue(),
                            task.getStatus(), names.get(task.getDecidedBy()), task.getComment(), task.getCreatedAt(),
                            task.getFinishedAt(), task.getDueAt(), task.isEscalation(),
                            mayDecide && task.getStatus() == TaskStatus.OPEN
                                    && (task.isEscalation() || !decidedByCaller.contains(index))
                                    && assigned(task, caller, roles)))
                    .toList();
            StepState state;
            if (skipped.contains(step.key())) {
                state = StepState.SKIPPED;
            } else if (stepTasks.stream().anyMatch(task -> task.status() == TaskStatus.REJECTED)) {
                state = StepState.REJECTED;
            } else if (Objects.equals(instance.getCurrentStep(), index)) {
                state = StepState.WAITING;
            } else if (approved.contains(step.key())) {
                state = StepState.APPROVED;
            } else {
                state = StepState.NOT_REACHED;
            }
            items.add(new StepItem(i, step.key(), step.name(), step.approval(), step.condition(), state, stepTasks));
        }
        WorkflowDefinition flow = definitions.findByIdAndOrganizationId(instance.getDefinitionId(),
                instance.getOrganizationId()).orElseThrow();
        return new InstanceResponse(instance.getId(), instance.getSubjectType(), subjectName(instance.getSubjectType()),
                instance.getSubjectId(), instance.getReference(), instance.getFacts(), flow.getId(), flow.getKey(),
                flow.getName(), versions.findById(instance.getVersionId()).orElseThrow().getNumber(),
                instance.getRound(), instance.getStatus(), names.get(instance.getStartedBy()), instance.getStartedAt(),
                instance.getFinishedAt(), items, events.stream().map(event -> new HistoryItem(event.getSequence(),
                        event.getEvent(), event.getStepKey(), names.get(event.getActorId()), event.getComment(),
                        event.getCreatedAt())).toList());
    }

    private static Set<String> keys(List<WorkflowHistoryEntry> events, HistoryEvent kind) {
        return events.stream().filter(event -> event.getEvent() == kind).map(WorkflowHistoryEntry::getStepKey)
                .collect(Collectors.toSet());
    }

    private static boolean assigned(WorkflowTask task, AuthenticatedUser caller, Set<String> roles) {
        return task.getAssigneeType() == AssigneeType.USER ? task.getAssigneeValue().equals(caller.username())
                : roles.contains(task.getAssigneeValue());
    }

    private static boolean canRead() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> WorkflowModule.READ.equals(authority.getAuthority()));
    }

    private String subjectName(String subjectType) {
        return subjects.describe(subjectType).map(WorkflowSubject::name).orElse(subjectType);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such approval or task.");
    }
}
