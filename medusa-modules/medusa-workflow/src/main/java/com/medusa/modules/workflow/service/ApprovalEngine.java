package com.medusa.modules.workflow.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.api.ApprovalOutcome;
import com.medusa.modules.workflow.api.ApprovalOutcomes;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.api.FactDefinition;
import com.medusa.modules.workflow.api.FactType;
import com.medusa.modules.workflow.domain.HistoryEvent;
import com.medusa.modules.workflow.domain.TaskStatus;
import com.medusa.modules.workflow.entity.WorkflowHistoryEntry;
import com.medusa.modules.workflow.entity.WorkflowInstance;
import com.medusa.modules.workflow.entity.WorkflowTask;
import com.medusa.modules.workflow.flow.Approval;
import com.medusa.modules.workflow.flow.Assignee;
import com.medusa.modules.workflow.flow.Conditions;
import com.medusa.modules.workflow.flow.FlowJson;
import com.medusa.modules.workflow.flow.FlowStep;
import com.medusa.modules.workflow.flow.AssigneeType;
import com.medusa.modules.workflow.flow.OverdueAction;
import com.medusa.modules.workflow.repository.WorkflowHistoryRepository;
import com.medusa.modules.workflow.repository.WorkflowInstanceRepository;
import com.medusa.modules.workflow.repository.WorkflowTaskRepository;
import com.medusa.modules.workflow.repository.WorkflowVersionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Moves an approval through its version's steps (decision 50). Steps run in order; a step whose
 * condition does not hold for the record's facts is skipped. A step that applies gets one task per
 * assignee, and is approved by one of them (ANY) or all of them (ALL). Any rejection rejects the
 * approval. Every move is written to the history. Callers hold the approval's lock.
 */
@Component
class ApprovalEngine {

    private final WorkflowVersionRepository versions;
    private final WorkflowInstanceRepository instances;
    private final WorkflowTaskRepository tasks;
    private final WorkflowHistoryRepository history;
    private final Subjects subjects;
    private final ObjectProvider<ApprovalOutcomes> outcomes;

    ApprovalEngine(WorkflowVersionRepository versions, WorkflowInstanceRepository instances,
            WorkflowTaskRepository tasks, WorkflowHistoryRepository history, Subjects subjects,
            ObjectProvider<ApprovalOutcomes> outcomes) {
        this.versions = versions;
        this.instances = instances;
        this.tasks = tasks;
        this.history = history;
        this.subjects = subjects;
        this.outcomes = outcomes;
    }

    List<FlowStep> steps(WorkflowInstance instance) {
        return FlowJson.read(versions.findById(instance.getVersionId()).orElseThrow().getSteps());
    }

    /** The first step from {@code from} on that applies to the facts, or null when none does. */
    Integer next(String subjectType, List<FlowStep> steps, Map<String, Object> facts, int from) {
        Map<String, FactType> types = subjects.describe(subjectType).orElseThrow().facts().stream()
                .collect(Collectors.toMap(FactDefinition::key, FactDefinition::type));
        for (int i = from; i < steps.size(); i++) {
            if (Conditions.holds(steps.get(i).condition(), facts, types)) {
                return i;
            }
        }
        return null;
    }

    /** Writes the start of a saved approval: skipped steps, then its first step's tasks or its approval. */
    void started(WorkflowInstance instance, List<FlowStep> steps, UUID actor, Instant now) {
        record(instance, HistoryEvent.STARTED, null, null, actor, null, now);
        enter(instance, steps, 0, actor, now);
    }

    /**
     * Records one approval of a task, and moves on when its step is approved. Calls the owning
     * module when the approval is approved.
     */
    void approve(WorkflowInstance instance, List<FlowStep> steps, WorkflowTask task, AuthenticatedUser by,
            String comment, Instant now) {
        task.decide(TaskStatus.APPROVED, by.id(), comment, now);
        tasks.saveAndFlush(task);
        record(instance, HistoryEvent.TASK_APPROVED, task.getStepKey(), task.getId(), by.id(), comment, now);
        FlowStep step = steps.get(task.getStepIndex());
        List<WorkflowTask> its = tasks.findByInstanceIdAndStepIndex(instance.getId(), task.getStepIndex());
        // After an escalation, the escalation task alone decides the step.
        if (!task.isEscalation() && step.approval() == Approval.ALL
                && its.stream().anyMatch(other -> other.getStatus() != TaskStatus.APPROVED)) {
            return;
        }
        its.stream().filter(other -> other.getStatus() == TaskStatus.OPEN).forEach(other -> {
            other.close(now);
            tasks.saveAndFlush(other);
        });
        record(instance, HistoryEvent.STEP_APPROVED, step.key(), null, by.id(), null, now);
        Integer next = next(instance.getSubjectType(), steps, instance.getFacts(), task.getStepIndex() + 1);
        if (next != null) {
            instance.moveTo(next);
        } else {
            instance.finish(ApprovalStatus.APPROVED, now);
        }
        instances.saveAndFlush(instance);
        enter(instance, steps, task.getStepIndex() + 1, by.id(), now);
        if (next == null) {
            tell(instance, by, comment);
        }
    }

    /** Records a rejection: the approval ends rejected, and the owning module is told. */
    void reject(WorkflowInstance instance, WorkflowTask task, AuthenticatedUser by, String comment, Instant now) {
        task.decide(TaskStatus.REJECTED, by.id(), comment, now);
        tasks.saveAndFlush(task);
        record(instance, HistoryEvent.TASK_REJECTED, task.getStepKey(), task.getId(), by.id(), comment, now);
        closeOpen(instance, now);
        instance.finish(ApprovalStatus.REJECTED, now);
        instances.saveAndFlush(instance);
        record(instance, HistoryEvent.REJECTED, task.getStepKey(), null, by.id(), comment, now);
        tell(instance, by, comment);
    }

    /**
     * Handles a step whose due time passed: escalates its open tasks to the one it names, or rejects
     * the approval. Does nothing when nothing is overdue now, so a second run changes nothing.
     *
     * @return whether anything changed
     */
    boolean overdue(WorkflowInstance instance, List<FlowStep> steps, Instant now) {
        if (instance.getStatus() != ApprovalStatus.RUNNING) {
            return false;
        }
        int index = instance.getCurrentStep();
        List<WorkflowTask> late = tasks.findByInstanceIdAndStepIndex(instance.getId(), index).stream()
                .filter(task -> task.isOverdue(now)).toList();
        FlowStep step = steps.get(index);
        if (late.isEmpty() || step.deadline() == null) {
            return false;
        }
        if (step.deadline().action() == OverdueAction.REJECT) {
            String reason = "Not decided within " + step.deadline().hours() + " hours.";
            record(instance, HistoryEvent.STEP_TIMED_OUT, step.key(), null, null, reason, now);
            closeOpen(instance, now);
            instance.finish(ApprovalStatus.REJECTED, now);
            instances.saveAndFlush(instance);
            record(instance, HistoryEvent.REJECTED, step.key(), null, null, reason, now);
            tell(instance, null, reason);
            return true;
        }
        tasks.findByInstanceIdAndStepIndex(instance.getId(), index).stream()
                .filter(task -> task.getStatus() == TaskStatus.OPEN).forEach(task -> {
                    task.escalated(now);
                    tasks.saveAndFlush(task);
                });
        Assignee to = step.deadline().escalateTo();
        WorkflowTask escalation = tasks.saveAndFlush(new WorkflowTask(instance.getOrganizationId(), instance.getId(),
                index, step.key(), step.name(), to.type(), to.value(), null, true, now));
        record(instance, HistoryEvent.STEP_ESCALATED, step.key(), escalation.getId(), null,
                "Not decided within " + step.deadline().hours() + " hours; now with "
                        + (to.type() == AssigneeType.ROLE ? "role " : "") + to.value() + ".", now);
        return true;
    }

    /** Withdraws a running approval. The owning module asked, so it is not told. */
    void cancel(WorkflowInstance instance, UUID by, String reason, Instant now) {
        closeOpen(instance, now);
        instance.finish(ApprovalStatus.CANCELLED, now);
        instances.saveAndFlush(instance);
        record(instance, HistoryEvent.CANCELLED, null, null, by, reason, now);
    }

    /**
     * Writes the steps skipped from {@code from} up to the instance's current step, then opens that
     * step's tasks; or, when the instance is already approved, writes the skipped rest and the approval.
     */
    private void enter(WorkflowInstance instance, List<FlowStep> steps, int from, UUID actor, Instant now) {
        int until = instance.getCurrentStep() == null ? steps.size() : instance.getCurrentStep();
        for (int i = from; i < until; i++) {
            record(instance, HistoryEvent.STEP_SKIPPED, steps.get(i).key(), null, actor, null, now);
        }
        if (instance.getCurrentStep() == null) {
            record(instance, HistoryEvent.APPROVED, null, null, actor, null, now);
            return;
        }
        FlowStep step = steps.get(until);
        Instant due = step.deadline() == null ? null : now.plus(Duration.ofHours(step.deadline().hours()));
        for (Assignee assignee : step.assignees()) {
            tasks.saveAndFlush(new WorkflowTask(instance.getOrganizationId(), instance.getId(), until, step.key(),
                    step.name(), assignee.type(), assignee.value(), due, false, now));
        }
        record(instance, HistoryEvent.STEP_STARTED, step.key(), null, actor, null, now);
    }

    private void closeOpen(WorkflowInstance instance, Instant now) {
        tasks.findByInstanceIdAndStatus(instance.getId(), TaskStatus.OPEN).forEach(open -> {
            open.close(now);
            tasks.saveAndFlush(open);
        });
    }

    private void tell(WorkflowInstance instance, AuthenticatedUser by, String comment) {
        ApprovalOutcome outcome = new ApprovalOutcome(instance.getId(), instance.getOrganizationId(),
                instance.getSubjectType(),
                instance.getSubjectId(), instance.getRound(), instance.getStatus(), by, comment);
        outcomes.orderedStream().filter(listener -> instance.getSubjectType().equals(listener.subjectType()))
                .forEach(listener -> {
                    if (outcome.status() == ApprovalStatus.APPROVED) {
                        listener.approved(outcome);
                    } else {
                        listener.rejected(outcome);
                    }
                });
    }

    private void record(WorkflowInstance instance, HistoryEvent event, String stepKey, UUID taskId, UUID actor,
            String comment, Instant now) {
        history.saveAndFlush(new WorkflowHistoryEntry(instance.getOrganizationId(), instance.getId(),
                history.lastSequence(instance.getId()) + 1, event, stepKey, taskId, actor, comment, now));
    }
}
