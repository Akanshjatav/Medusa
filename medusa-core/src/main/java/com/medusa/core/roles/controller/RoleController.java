package com.medusa.core.roles.controller;

import com.medusa.core.roles.dto.RoleChange;
import com.medusa.core.roles.dto.RoleDetailResponse;
import com.medusa.core.roles.dto.RoleRequest;
import com.medusa.core.roles.dto.RoleResponse;
import com.medusa.core.roles.service.RoleService;
import com.medusa.core.security.CurrentUser;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/roles")
class RoleController {

    private final RoleService service;

    RoleController(RoleService service) {
        this.service = service;
    }

    @GetMapping
    List<RoleResponse> list(@AuthenticationPrincipal CurrentUser caller) {
        return service.list(caller);
    }

    @GetMapping("/{id}")
    RoleDetailResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.get(caller, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    RoleDetailResponse create(@AuthenticationPrincipal CurrentUser caller, @Valid @RequestBody RoleRequest request) {
        return service.create(caller, request);
    }

    @PutMapping("/{id}")
    RoleDetailResponse update(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id,
            @Valid @RequestBody RoleChange change) {
        return service.update(caller, id, change);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        service.delete(caller, id);
    }
}
