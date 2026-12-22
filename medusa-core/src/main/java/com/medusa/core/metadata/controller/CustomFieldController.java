package com.medusa.core.metadata.controller;

import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.core.metadata.dto.CreateCustomFieldRequest;
import com.medusa.core.metadata.dto.CustomFieldDefinitionRequest;
import com.medusa.core.metadata.dto.CustomFieldResponse;
import com.medusa.core.metadata.dto.CustomizableEntityResponse;
import com.medusa.core.metadata.service.CustomFieldService;
import com.medusa.core.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/v1/platform/custom-fields")
class CustomFieldController {

    private final CustomFieldService service;

    CustomFieldController(CustomFieldService service) {
        this.service = service;
    }

    @GetMapping("/entities")
    List<CustomizableEntityResponse> entities() {
        return service.entities();
    }

    /** What forms and lists show. Every signed-in user may read it; it holds labels, not data. */
    @GetMapping("/published")
    List<CustomFieldDefinition> published(@RequestParam String entity) {
        return service.published(entity);
    }

    @GetMapping
    List<CustomFieldResponse> list(@RequestParam String entity) {
        return service.list(entity);
    }

    @GetMapping("/{id}")
    CustomFieldResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CustomFieldResponse create(@AuthenticationPrincipal CurrentUser caller,
            @Valid @RequestBody CreateCustomFieldRequest request) {
        return service.create(caller, request);
    }

    @PutMapping("/{id}/draft")
    CustomFieldResponse changeDraft(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id,
            @Valid @RequestBody CustomFieldDefinitionRequest request) {
        return service.changeDraft(caller, id, request);
    }

    /** 204 when the field was only ever a draft and is gone now. */
    @DeleteMapping("/{id}/draft")
    ResponseEntity<CustomFieldResponse> discardDraft(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.discardDraft(caller, id).map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/{id}/publish")
    CustomFieldResponse publish(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.publish(caller, id);
    }

    @PostMapping("/{id}/versions/{version}/restore")
    CustomFieldResponse restore(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id,
            @PathVariable int version) {
        return service.restore(caller, id, version);
    }

    @PostMapping("/{id}/retire")
    CustomFieldResponse retire(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.retire(caller, id);
    }
}
