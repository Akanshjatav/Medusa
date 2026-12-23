package com.medusa.modules.workflow.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.api.ApprovalInstance;
import com.medusa.modules.workflow.api.ApprovalRequest;
import com.medusa.modules.workflow.api.ApprovalStatus;
import com.medusa.modules.workflow.api.FactDefinition;
import com.medusa.modules.workflow.api.WorkflowApprovals;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.domain.VersionStatus;
import com.medusa.modules.workflow.entity.WorkflowDefinition;
import com.medusa.modules.workflow.entity.WorkflowInstance;
import com.medusa.modules.workflow.entity.WorkflowVersion;
import com.medusa.modules.workflow.flow.FlowValidator;
import com.medusa.modules.workflow.repository.WorkflowDefinitionRepository;
import com.medusa.modules.workflow.repository.WorkflowInstanceRepository;
import com.medusa.modules.workflow.repository.WorkflowVersionRepository;
import com.medusa.modules.workflow.flow.FlowJson;
import com.medusa.modules.workflow.flow.FlowStep;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Approvals that modules start for their records (decision 49). An approval runs on the version
 * published when it started, with the record's facts as they were then. A record has at most one
 * running approval: starting again returns it, and two starts at once wait for each other on a lock
 * of the record. After a rejection or cancellation, starting again begins the next round. The
 * engine opens the first step that applies (decision 50).
 */
@Service
class ApprovalService implements WorkflowApprovals {

    private final WorkflowDefinitionRepository definitions;
    private final WorkflowVersionRepository versions;
    private final WorkflowInstanceRepository instances;
    private final Subjects subjects;
    private final ModuleStatus modules;
    private final JdbcClient jdbc;
    private final ApprovalEngine engine;
    private final Clock clock;

    ApprovalService(WorkflowDefinitionRepository definitions, WorkflowVersionRepository versions,
            WorkflowInstanceRepository instances, Subjects subjects, ModuleStatus modules, JdbcClient jdbc,
            ApprovalEngine engine, Clock clock) {
        this.definitions = definitions;
        this.versions = versions;
        this.instances = instances;
        this.subjects = subjects;
        this.modules = modules;
        this.jdbc = jdbc;
        this.engine = engine;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasPublishedFlow(UUID organizationId, String subjectType) {
        return published(organizationId, subjectType).isPresent();
    }

    @Override
    @Transactional
    public ApprovalInstance start(AuthenticatedUser caller, ApprovalRequest request) {
        UUID organizationId = caller.organizationId();
        WorkflowSubject subject = subjects.describe(request.subjectType())
                .orElseThrow(() -> new IllegalArgumentException("Unknown kind of record: " + request.subjectType()));
        if (request.subjectId() == null) {
            throw new IllegalArgumentException("The record to approve is missing");
        }
        Map<String, Object> facts = facts(subject, request.facts() == null ? Map.of() : request.facts());
        lockRecord(organizationId, subject.key(), request.subjectId());
        Optional<WorkflowInstance> latest = instances.findFirstByOrganizationIdAndSubjectTypeAndSubjectIdOrderByRoundDesc(
                organizationId, subject.key(), request.subjectId());
        if (latest.isPresent() && (latest.get().getStatus() == ApprovalStatus.RUNNING
                || latest.get().getStatus() == ApprovalStatus.APPROVED)) {
            return instance(latest.get());
        }
        Published flow = published(organizationId, subject.key()).orElseThrow(() -> new IllegalStateException(
                "There is no published flow for " + subject.key()));
        List<FlowStep> steps = FlowJson.read(flow.version().getSteps());
        Instant now = clock.instant();
        WorkflowInstance started = instances.saveAndFlush(new WorkflowInstance(organizationId,
                flow.definition().getId(), flow.version().getId(), subject.key(), request.subjectId(),
                request.reference(), facts, latest.map(WorkflowInstance::getRound).orElse(0) + 1,
                engine.next(subject.key(), steps, facts, 0), caller.id(), now));
        engine.started(started, steps, caller.id(), now);
        return instance(started);
    }

    @Override
    @Transactional
    public Optional<ApprovalInstance> cancel(AuthenticatedUser caller, String subjectType, UUID subjectId,
            String reason) {
        UUID organizationId = caller.organizationId();
        lockRecord(organizationId, subjectType, subjectId);
        Optional<WorkflowInstance> running = instances.runningId(organizationId, subjectType, subjectId)
                .flatMap(id -> instances.lockByIdAndOrganizationId(id, organizationId))
                .filter(instance -> instance.getStatus() == ApprovalStatus.RUNNING);
        running.ifPresent(instance -> engine.cancel(instance, caller.id(),
                reason == null || reason.isBlank() ? null : reason.strip(), clock.instant()));
        return running.map(this::instance);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ApprovalInstance> latest(UUID organizationId, String subjectType, UUID subjectId) {
        return instances.findFirstByOrganizationIdAndSubjectTypeAndSubjectIdOrderByRoundDesc(organizationId,
                subjectType, subjectId).map(this::instance);
    }

    /** Two calls for the same record wait for each other. */
    private void lockRecord(UUID organizationId, String subjectType, UUID subjectId) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "workflow.subject:" + organizationId + ":" + subjectType + ":" + subjectId)
                .query(Object.class).list();
    }

    private Optional<Published> published(UUID organizationId, String subjectType) {
        if (!modules.isActive(WorkflowModule.ID) || subjects.find(subjectType).isEmpty()) {
            return Optional.empty();
        }
        return definitions.findByOrganizationIdAndSubjectType(organizationId, subjectType)
                .flatMap(definition -> versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.PUBLISHED)
                        .map(version -> new Published(definition, version)));
    }

    /** Only facts the kind of record declares, each in the form conditions compare. */
    private static Map<String, Object> facts(WorkflowSubject subject, Map<String, Object> given) {
        Map<String, FactDefinition> declared = subject.facts().stream()
                .collect(Collectors.toMap(FactDefinition::key, Function.identity()));
        Map<String, Object> facts = new LinkedHashMap<>();
        given.forEach((key, value) -> {
            FactDefinition fact = declared.get(key);
            if (fact == null) {
                throw new IllegalArgumentException(subject.key() + " has no fact " + key);
            }
            if (value == null) {
                return;
            }
            Object fixed = FlowValidator.value(fact.type(), value);
            if (fixed == null) {
                throw new IllegalArgumentException("The fact " + key + " is not a " + fact.type());
            }
            facts.put(key, fixed);
        });
        return facts;
    }

    private ApprovalInstance instance(WorkflowInstance instance) {
        WorkflowDefinition definition = definitions.findByIdAndOrganizationId(instance.getDefinitionId(),
                instance.getOrganizationId()).orElseThrow();
        WorkflowVersion version = versions.findById(instance.getVersionId()).orElseThrow();
        return new ApprovalInstance(instance.getId(), instance.getSubjectType(), instance.getSubjectId(),
                definition.getKey(), version.getNumber(), instance.getRound(), instance.getStatus());
    }

    private record Published(WorkflowDefinition definition, WorkflowVersion version) {
    }
}
