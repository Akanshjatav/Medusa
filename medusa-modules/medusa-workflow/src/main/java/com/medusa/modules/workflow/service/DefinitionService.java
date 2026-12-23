package com.medusa.modules.workflow.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.domain.VersionStatus;
import com.medusa.modules.workflow.dto.DefinitionListItem;
import com.medusa.modules.workflow.dto.DefinitionRequest;
import com.medusa.modules.workflow.dto.DefinitionResponse;
import com.medusa.modules.workflow.dto.DefinitionUpdate;
import com.medusa.modules.workflow.dto.DraftRequest;
import com.medusa.modules.workflow.dto.PageResponse;
import com.medusa.modules.workflow.dto.PublishRequest;
import com.medusa.modules.workflow.dto.SubjectResponse;
import com.medusa.modules.workflow.dto.VersionResponse;
import com.medusa.modules.workflow.dto.VersionSummary;
import com.medusa.modules.workflow.entity.WorkflowDefinition;
import com.medusa.modules.workflow.entity.WorkflowVersion;
import com.medusa.modules.workflow.flow.FlowJson;
import com.medusa.modules.workflow.flow.FlowStep;
import com.medusa.modules.workflow.flow.FlowValidator;
import com.medusa.modules.workflow.flow.InvalidFlowException;
import com.medusa.modules.workflow.repository.WorkflowDefinitionRepository;
import com.medusa.modules.workflow.repository.WorkflowInstanceRepository;
import com.medusa.modules.workflow.repository.WorkflowVersionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Approval flows and their versions (decision 49). A flow has at most one draft, which can change,
 * and at most one published version, which never does. Publishing a draft retires the version
 * before it; approvals already running carry on with the version they started on. Every change to
 * a flow's versions is made under a lock on the flow, so two publishers cannot both win.
 */
@Service
public class DefinitionService {

    private final WorkflowDefinitionRepository definitions;
    private final WorkflowVersionRepository versions;
    private final WorkflowInstanceRepository instances;
    private final Subjects subjects;
    private final FlowValidator validator;
    private final AuditRecorder audit;
    private final Clock clock;

    DefinitionService(WorkflowDefinitionRepository definitions, WorkflowVersionRepository versions,
            WorkflowInstanceRepository instances, Subjects subjects, FlowValidator validator, AuditRecorder audit,
            Clock clock) {
        this.definitions = definitions;
        this.versions = versions;
        this.instances = instances;
        this.subjects = subjects;
        this.validator = validator;
        this.audit = audit;
        this.clock = clock;
    }

    /** The kinds of records a new flow can approve now: those whose modules are active. */
    @PreAuthorize("hasAuthority('" + WorkflowModule.READ + "')")
    public List<SubjectResponse> subjects() {
        return subjects.available().stream()
                .map(subject -> new SubjectResponse(subject.key(), subject.name(), subject.moduleId(), subject.facts()))
                .toList();
    }

    @PreAuthorize("hasAuthority('" + WorkflowModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<DefinitionListItem> list(AuthenticatedUser caller, int page, int size, String subjectType) {
        Page<WorkflowDefinition> found = definitions.search(caller.organizationId(), subjectType,
                PageRequest.of(page, size, Sort.by("name", "key")));
        Map<UUID, List<WorkflowVersion>> current = versions.findByDefinitionIdInAndStatusIn(
                found.map(WorkflowDefinition::getId).toList(), EnumSet.of(VersionStatus.DRAFT, VersionStatus.PUBLISHED))
                .stream().collect(Collectors.groupingBy(WorkflowVersion::getDefinitionId));
        return PageResponse.from(found, definition -> {
            List<WorkflowVersion> its = current.getOrDefault(definition.getId(), List.of());
            return new DefinitionListItem(definition.getId(), definition.getKey(), definition.getName(),
                    definition.getSubjectType(), subjectName(definition.getSubjectType()),
                    number(its, VersionStatus.PUBLISHED), number(its, VersionStatus.DRAFT), definition.getUpdatedAt());
        });
    }

    @PreAuthorize("hasAuthority('" + WorkflowModule.READ + "')")
    @Transactional(readOnly = true)
    public DefinitionResponse get(AuthenticatedUser caller, UUID id) {
        return response(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + WorkflowModule.READ + "')")
    @Transactional(readOnly = true)
    public VersionResponse version(AuthenticatedUser caller, UUID id, int number) {
        WorkflowDefinition definition = find(caller, id);
        return response(versions.findByDefinitionIdAndNumber(definition.getId(), number)
                .orElseThrow(() -> notFound("The flow has no version " + number + ".")));
    }

    /** Makes the flow with its first draft, version 1. One flow per kind of record. */
    @PreAuthorize("hasAuthority('" + WorkflowModule.MANAGE + "')")
    @Transactional
    public DefinitionResponse create(AuthenticatedUser caller, DefinitionRequest request) {
        UUID organizationId = caller.organizationId();
        WorkflowSubject subject = available(request.subjectType());
        if (definitions.existsByOrganizationIdAndKey(organizationId, request.key())) {
            throw conflict("Another flow has the key '" + request.key() + "'.");
        }
        if (definitions.existsByOrganizationIdAndSubjectType(organizationId, subject.key())) {
            throw conflict(subject.name() + " already have a flow. Change that flow instead.");
        }
        List<FlowStep> steps = checked(organizationId, subject, request.steps() == null ? List.of() : request.steps(),
                false);
        Instant now = clock.instant();
        WorkflowDefinition definition;
        try {
            definition = definitions.saveAndFlush(new WorkflowDefinition(organizationId, request.key(),
                    request.name().strip(), blankToNull(request.description()), subject.key(), caller.id(), now));
        } catch (DataIntegrityViolationException e) {
            throw conflict("Another flow has this key or kind of record.");
        }
        versions.saveAndFlush(new WorkflowVersion(organizationId, definition.getId(), 1, FlowJson.write(steps),
                caller.id(), now));
        audit.record(caller, "workflow.definition.created", "workflow-definition:" + definition.getId(),
                definition.getKey());
        return response(definition);
    }

    @PreAuthorize("hasAuthority('" + WorkflowModule.MANAGE + "')")
    @Transactional
    public DefinitionResponse update(AuthenticatedUser caller, UUID id, DefinitionUpdate request) {
        WorkflowDefinition definition = lock(caller, id);
        definition.rename(request.name().strip(), blankToNull(request.description()), caller.id(), clock.instant());
        return response(definitions.saveAndFlush(definition));
    }

    /** Only a flow that was never published can be deleted; a published one keeps its history. */
    @PreAuthorize("hasAuthority('" + WorkflowModule.MANAGE + "')")
    @Transactional
    public void delete(AuthenticatedUser caller, UUID id) {
        WorkflowDefinition definition = lock(caller, id);
        if (versions.existsByDefinitionIdAndStatusNot(definition.getId(), VersionStatus.DRAFT)
                || instances.existsByDefinitionId(definition.getId())) {
            throw conflict("A flow that was published cannot be deleted.");
        }
        versions.findByDefinitionIdOrderByNumberDesc(definition.getId()).forEach(versions::delete);
        definitions.delete(definition);
        audit.record(caller, "workflow.definition.deleted", "workflow-definition:" + definition.getId(),
                definition.getKey());
    }

    /** Saves the draft's steps, making a draft with the next number when there is none. */
    @PreAuthorize("hasAuthority('" + WorkflowModule.MANAGE + "')")
    @Transactional
    public VersionResponse saveDraft(AuthenticatedUser caller, UUID id, DraftRequest request) {
        WorkflowDefinition definition = lock(caller, id);
        WorkflowSubject subject = available(definition.getSubjectType());
        String steps = FlowJson.write(checked(caller.organizationId(), subject, request.steps(), false));
        Instant now = clock.instant();
        WorkflowVersion draft = versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.DRAFT)
                .map(existing -> {
                    existing.change(steps, now);
                    return existing;
                })
                .orElseGet(() -> new WorkflowVersion(caller.organizationId(), definition.getId(),
                        versions.lastNumber(definition.getId()) + 1, steps, caller.id(), now));
        definition.touched(caller.id(), now);
        definitions.saveAndFlush(definition);
        return response(versions.saveAndFlush(draft));
    }

    /** Throws the draft away. A flow's only version cannot go: delete the flow instead. */
    @PreAuthorize("hasAuthority('" + WorkflowModule.MANAGE + "')")
    @Transactional
    public DefinitionResponse deleteDraft(AuthenticatedUser caller, UUID id) {
        WorkflowDefinition definition = lock(caller, id);
        WorkflowVersion draft = versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.DRAFT)
                .orElseThrow(() -> notFound("The flow has no draft."));
        if (!versions.existsByDefinitionIdAndStatusNot(definition.getId(), VersionStatus.DRAFT)) {
            throw refused("The draft is the flow's only version. Delete the flow instead.");
        }
        versions.delete(draft);
        definition.touched(caller.id(), clock.instant());
        return response(definitions.saveAndFlush(definition));
    }

    /**
     * Publishes the draft the caller saw: it becomes the version new approvals start on, and the
     * version published before is retired. The steps are checked again, as roles and people may
     * have changed since the draft was saved.
     */
    @PreAuthorize("hasAuthority('" + WorkflowModule.MANAGE + "')")
    @Transactional
    public DefinitionResponse publish(AuthenticatedUser caller, UUID id, PublishRequest request) {
        WorkflowDefinition definition = lock(caller, id);
        WorkflowVersion draft = versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.DRAFT)
                .orElseThrow(() -> refused("The flow has no draft to publish."));
        if (draft.getRevision() != request.revision()) {
            throw conflict("The draft changed since you opened it. Open it again and check it before publishing.");
        }
        checked(caller.organizationId(), available(definition.getSubjectType()), FlowJson.read(draft.getSteps()),
                true);
        Instant now = clock.instant();
        versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.PUBLISHED).ifPresent(published -> {
            published.retire(now);
            versions.saveAndFlush(published);
        });
        draft.publish(caller.id(), now);
        versions.saveAndFlush(draft);
        definition.touched(caller.id(), now);
        definitions.saveAndFlush(definition);
        audit.record(caller, "workflow.definition.published", "workflow-definition:" + definition.getId(),
                definition.getKey() + " version " + draft.getNumber());
        return response(definition);
    }

    private WorkflowDefinition find(AuthenticatedUser caller, UUID id) {
        return definitions.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> notFound("There is no such flow."));
    }

    private WorkflowDefinition lock(AuthenticatedUser caller, UUID id) {
        return definitions.lockByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> notFound("There is no such flow."));
    }

    private WorkflowSubject available(String subjectType) {
        return subjects.find(subjectType).orElseThrow(() -> refused(subjects.describe(subjectType).isPresent()
                ? "The module that owns these records is not active."
                : "There is no kind of record '" + subjectType + "' to approve."));
    }

    private List<FlowStep> checked(UUID organizationId, WorkflowSubject subject, List<FlowStep> steps,
            boolean publishing) {
        try {
            return validator.check(organizationId, subject, steps, publishing);
        } catch (InvalidFlowException e) {
            throw refused(e.getMessage());
        }
    }

    private DefinitionResponse response(WorkflowDefinition definition) {
        List<VersionSummary> its = versions.findByDefinitionIdOrderByNumberDesc(definition.getId()).stream()
                .map(version -> new VersionSummary(version.getNumber(), version.getStatus(),
                        FlowJson.read(version.getSteps()).size(), version.getCreatedAt(), version.getUpdatedAt(),
                        version.getPublishedAt(), version.getRetiredAt()))
                .toList();
        return new DefinitionResponse(definition.getId(), definition.getKey(), definition.getName(),
                definition.getDescription(), definition.getSubjectType(), subjectName(definition.getSubjectType()),
                subjects.find(definition.getSubjectType()).isPresent(), its, definition.getCreatedAt(),
                definition.getUpdatedAt());
    }

    private static VersionResponse response(WorkflowVersion version) {
        return new VersionResponse(version.getDefinitionId(), version.getNumber(), version.getStatus(),
                version.getRevision(), FlowJson.read(version.getSteps()), version.getCreatedAt(),
                version.getUpdatedAt(), version.getPublishedAt(), version.getRetiredAt());
    }

    private String subjectName(String subjectType) {
        return subjects.describe(subjectType).map(WorkflowSubject::name).orElse(subjectType);
    }

    private static Integer number(List<WorkflowVersion> versions, VersionStatus status) {
        return versions.stream().filter(version -> version.getStatus() == status)
                .map(WorkflowVersion::getNumber).findFirst().orElse(null);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    static ResponseStatusException notFound(String message) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, message);
    }
}
