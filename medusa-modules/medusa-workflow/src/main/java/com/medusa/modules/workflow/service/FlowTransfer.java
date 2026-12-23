package com.medusa.modules.workflow.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.contracts.transfer.TransferableConfiguration;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.domain.VersionStatus;
import com.medusa.modules.workflow.dto.DefinitionRequest;
import com.medusa.modules.workflow.dto.DefinitionUpdate;
import com.medusa.modules.workflow.dto.DraftRequest;
import com.medusa.modules.workflow.dto.PublishRequest;
import com.medusa.modules.workflow.entity.WorkflowDefinition;
import com.medusa.modules.workflow.entity.WorkflowVersion;
import com.medusa.modules.workflow.flow.FlowJson;
import com.medusa.modules.workflow.flow.FlowStep;
import com.medusa.modules.workflow.flow.FlowValidator;
import com.medusa.modules.workflow.flow.InvalidFlowException;
import com.medusa.modules.workflow.repository.WorkflowDefinitionRepository;
import com.medusa.modules.workflow.repository.WorkflowVersionRepository;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Published approval flows in the configuration package (decision 54). A flow is named by its key;
 * its steps name roles by code and people by username, which must exist where it is imported. An
 * import publishes the steps as the flow's next version; a flow with an unpublished draft is left
 * alone, so nobody's work in progress is lost.
 */
@Component
class FlowTransfer implements TransferableConfiguration {

    private static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9-]{0,59}");
    private static final Set<String> FIELDS = Set.of("key", "name", "description", "subjectType", "steps");

    private final WorkflowDefinitionRepository definitions;
    private final WorkflowVersionRepository versions;
    private final DefinitionService service;
    private final Subjects subjects;
    private final FlowValidator validator;

    FlowTransfer(WorkflowDefinitionRepository definitions, WorkflowVersionRepository versions,
            DefinitionService service, Subjects subjects, FlowValidator validator) {
        this.definitions = definitions;
        this.versions = versions;
        this.service = service;
        this.subjects = subjects;
        this.validator = validator;
    }

    @Override
    public String moduleId() {
        return WorkflowModule.ID;
    }

    @Override
    public String kind() {
        return "workflow.flow";
    }

    @Override
    public String permission() {
        return WorkflowModule.MANAGE;
    }

    @Override
    public List<Map<String, Object>> export(UUID organizationId) {
        List<Map<String, Object>> items = new ArrayList<>();
        for (WorkflowDefinition definition : definitions.findByOrganizationIdOrderByKey(organizationId)) {
            versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.PUBLISHED).ifPresent(published -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("key", definition.getKey());
                item.put("name", definition.getName());
                item.put("description", definition.getDescription());
                item.put("subjectType", definition.getSubjectType());
                item.put("steps", FlowJson.plain(FlowJson.read(published.getSteps())));
                items.add(item);
            });
        }
        return items;
    }

    @Override
    public List<Planned> plan(AuthenticatedUser caller, List<Map<String, Object>> items) {
        UUID organizationId = caller.organizationId();
        List<Planned> planned = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        Set<String> seenSubjects = new HashSet<>();
        for (Map<String, Object> item : items) {
            String key = text(item.get("key"));
            String name = text(item.get("name"));
            String label = "Flow · " + (name == null ? key : name);
            String description = text(item.get("description"));
            String subjectType = text(item.get("subjectType"));
            if (!FIELDS.containsAll(item.keySet()) || key == null || !KEY.matcher(key).matches() || name == null
                    || name.isBlank() || name.length() > 100 || (description != null && description.length() > 500)
                    || subjectType == null) {
                planned.add(Planned.blocked(label, "The flow is not in the expected form."));
                continue;
            }
            if (!seenKeys.add(key) || !seenSubjects.add(subjectType)) {
                planned.add(Planned.blocked(label, "The package has this flow, or a flow for these records, twice."));
                continue;
            }
            Optional<WorkflowSubject> subject = subjects.find(subjectType);
            if (subject.isEmpty()) {
                planned.add(Planned.blocked(label, "No active module here has records of the kind " + subjectType
                        + "."));
                continue;
            }
            List<FlowStep> steps;
            try {
                steps = validator.check(organizationId, subject.get(), FlowJson.from(item.get("steps")), true);
            } catch (IllegalArgumentException | InvalidFlowException e) {
                planned.add(Planned.blocked(label, e.getMessage()));
                continue;
            }
            String stripped = name.strip();
            String note = description == null || description.isBlank() ? null : description.strip();
            Optional<WorkflowDefinition> existing = definitions.findByOrganizationIdAndKey(organizationId, key);
            if (existing.isEmpty()) {
                if (definitions.existsByOrganizationIdAndSubjectType(organizationId, subjectType)) {
                    planned.add(Planned.blocked(label, subject.get().name()
                            + " already have a flow here with another key."));
                    continue;
                }
                planned.add(new Planned(label, Action.CREATE, "Published as version 1", () -> {
                    UUID id = service.create(caller, new DefinitionRequest(key, stripped, note, subjectType, steps)).id();
                    service.publish(caller, id, new PublishRequest(1));
                }));
                continue;
            }
            WorkflowDefinition definition = existing.get();
            if (!definition.getSubjectType().equals(subjectType)) {
                planned.add(Planned.blocked(label, "The flow here approves other records."));
                continue;
            }
            if (versions.findByDefinitionIdAndStatus(definition.getId(), VersionStatus.DRAFT).isPresent()) {
                planned.add(Planned.blocked(label, "It has an unpublished draft here. Publish or discard it first."));
                continue;
            }
            Optional<WorkflowVersion> published = versions.findByDefinitionIdAndStatus(definition.getId(),
                    VersionStatus.PUBLISHED);
            boolean sameSteps = published.isPresent() && same(organizationId, subject.get(), published.get(), steps);
            boolean sameNames = definition.getName().equals(stripped)
                    && Objects.equals(definition.getDescription(), note);
            if (sameSteps && sameNames) {
                planned.add(Planned.unchanged(label));
                continue;
            }
            UUID id = definition.getId();
            planned.add(new Planned(label, Action.UPDATE, sameSteps ? "Its name or description changes."
                    : "Its steps are published as the next version.", () -> {
                        if (!sameNames) {
                            service.update(caller, id, new DefinitionUpdate(stripped, note));
                        }
                        if (!sameSteps) {
                            int revision = service.saveDraft(caller, id, new DraftRequest(steps)).revision();
                            service.publish(caller, id, new PublishRequest(revision));
                        }
                    }));
        }
        return planned;
    }

    /** Compared in their fixed forms, as stored numbers read back in another form. */
    private boolean same(UUID organizationId, WorkflowSubject subject, WorkflowVersion published,
            List<FlowStep> steps) {
        try {
            return FlowJson.write(validator.check(organizationId, subject, FlowJson.read(published.getSteps()), true))
                    .equals(FlowJson.write(steps));
        } catch (InvalidFlowException e) {
            return false;
        }
    }

    private static String text(Object value) {
        return value instanceof String text ? text : null;
    }
}
