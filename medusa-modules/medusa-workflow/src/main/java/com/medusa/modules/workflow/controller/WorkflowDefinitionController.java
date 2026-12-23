package com.medusa.modules.workflow.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.dto.DefinitionListItem;
import com.medusa.modules.workflow.dto.DefinitionRequest;
import com.medusa.modules.workflow.dto.DefinitionResponse;
import com.medusa.modules.workflow.dto.DefinitionUpdate;
import com.medusa.modules.workflow.dto.DraftRequest;
import com.medusa.modules.workflow.dto.PageResponse;
import com.medusa.modules.workflow.dto.PublishRequest;
import com.medusa.modules.workflow.dto.SubjectResponse;
import com.medusa.modules.workflow.dto.VersionResponse;
import com.medusa.modules.workflow.service.DefinitionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workflow")
@RequiresActiveModule(WorkflowModule.ID)
public class WorkflowDefinitionController {

    private final DefinitionService definitions;

    WorkflowDefinitionController(DefinitionService definitions) {
        this.definitions = definitions;
    }

    /** The kinds of records a flow can approve, with the facts its conditions may look at. */
    @GetMapping("/subjects")
    public List<SubjectResponse> subjects() {
        return definitions.subjects();
    }

    @GetMapping("/definitions")
    public PageResponse<DefinitionListItem> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String subjectType) {
        return definitions.list(user, page, size, subjectType);
    }

    @GetMapping("/definitions/{id}")
    public DefinitionResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return definitions.get(user, id);
    }

    @PostMapping("/definitions")
    @ResponseStatus(HttpStatus.CREATED)
    public DefinitionResponse create(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody DefinitionRequest request) {
        return definitions.create(user, request);
    }

    @PutMapping("/definitions/{id}")
    public DefinitionResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody DefinitionUpdate request) {
        return definitions.update(user, id, request);
    }

    /** Only a flow that was never published. */
    @DeleteMapping("/definitions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        definitions.delete(user, id);
    }

    @GetMapping("/definitions/{id}/versions/{number}")
    public VersionResponse version(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @PathVariable int number) {
        return definitions.version(user, id, number);
    }

    /** Saves the draft, or starts a new one with the next number. */
    @PutMapping("/definitions/{id}/draft")
    public VersionResponse saveDraft(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody DraftRequest request) {
        return definitions.saveDraft(user, id, request);
    }

    @DeleteMapping("/definitions/{id}/draft")
    public DefinitionResponse deleteDraft(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return definitions.deleteDraft(user, id);
    }

    @PostMapping("/definitions/{id}/draft/publish")
    public DefinitionResponse publish(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody PublishRequest request) {
        return definitions.publish(user, id, request);
    }
}
