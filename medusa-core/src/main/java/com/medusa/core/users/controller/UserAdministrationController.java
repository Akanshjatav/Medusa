package com.medusa.core.users.controller;

import com.medusa.core.common.response.PageResponse;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.dto.AssignRolesRequest;
import com.medusa.core.users.dto.CreateUserRequest;
import com.medusa.core.users.dto.PasswordResetRequest;
import com.medusa.core.users.dto.UserResponse;
import com.medusa.core.users.service.UserAdministrationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/v1/platform/users")
class UserAdministrationController {

    private final UserAdministrationService service;

    UserAdministrationController(UserAdministrationService service) {
        this.service = service;
    }

    @GetMapping
    PageResponse<UserResponse> list(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(defaultValue = "username") @Pattern(regexp = "username|email|createdAt|active") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        return service.list(currentUser, page, size, search,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by("username")));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    UserResponse create(
            @AuthenticationPrincipal CurrentUser currentUser, @Valid @RequestBody CreateUserRequest request) {
        return service.create(currentUser, request);
    }

    @GetMapping("/{id}")
    UserResponse get(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id) {
        return service.get(currentUser, id);
    }

    @PostMapping("/{id}/activate")
    UserResponse activate(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id) {
        return service.activate(currentUser, id);
    }

    @PostMapping("/{id}/password")
    UserResponse resetPassword(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id,
            @Valid @RequestBody PasswordResetRequest request) {
        return service.resetPassword(currentUser, id, request.temporaryPassword());
    }

    @PostMapping("/{id}/unlock")
    UserResponse unlock(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id) {
        return service.unlock(currentUser, id);
    }

    @PostMapping("/{id}/deactivate")
    UserResponse deactivate(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable UUID id) {
        return service.deactivate(currentUser, id);
    }

    @PutMapping("/{id}/roles")
    UserResponse assignRoles(
            @AuthenticationPrincipal CurrentUser currentUser,
            @PathVariable UUID id,
            @Valid @RequestBody AssignRolesRequest request) {
        return service.assignRoles(currentUser, id, request.roleIds());
    }
}
