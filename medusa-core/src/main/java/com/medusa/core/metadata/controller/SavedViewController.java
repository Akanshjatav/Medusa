package com.medusa.core.metadata.controller;

import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.metadata.dto.CreateSavedViewRequest;
import com.medusa.core.metadata.dto.SavedViewRequest;
import com.medusa.core.metadata.dto.SavedViewResponse;
import com.medusa.core.metadata.service.SavedViewService;
import com.medusa.core.security.CurrentUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.authority.AuthorityUtils;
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

/** Saved views of lists. Every signed-in user may keep their own. */
@RestController
@RequestMapping("/api/v1/platform/saved-views")
class SavedViewController {

    private final SavedViewService service;

    SavedViewController(SavedViewService service) {
        this.service = service;
    }

    @GetMapping
    List<SavedViewResponse> list(@AuthenticationPrincipal CurrentUser caller, Authentication authentication,
            @RequestParam String list) {
        return service.list(caller, mayShare(authentication), list);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    SavedViewResponse create(@AuthenticationPrincipal CurrentUser caller, Authentication authentication,
            @Valid @RequestBody CreateSavedViewRequest request) {
        return service.create(caller, mayShare(authentication), request);
    }

    @PutMapping("/{id}")
    SavedViewResponse update(@AuthenticationPrincipal CurrentUser caller, Authentication authentication,
            @PathVariable UUID id, @Valid @RequestBody SavedViewRequest request) {
        return service.update(caller, mayShare(authentication), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal CurrentUser caller, Authentication authentication, @PathVariable UUID id) {
        service.delete(caller, mayShare(authentication), id);
    }

    private static boolean mayShare(Authentication authentication) {
        return AuthorityUtils.authorityListToSet(authentication.getAuthorities())
                .contains(PlatformPermissions.VIEW_SHARE);
    }
}
