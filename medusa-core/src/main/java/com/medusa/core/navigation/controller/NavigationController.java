package com.medusa.core.navigation.controller;

import com.medusa.core.navigation.dto.NavigationItemResponse;
import com.medusa.core.navigation.service.NavigationService;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Open to every logged-in user: the result only contains what that user may see. */
@RestController
@RequestMapping("/api/v1/platform/navigation")
class NavigationController {

    private final NavigationService service;

    NavigationController(NavigationService service) {
        this.service = service;
    }

    @GetMapping
    List<NavigationItemResponse> list(Authentication authentication) {
        return service.visibleTo(AuthorityUtils.authorityListToSet(authentication.getAuthorities()));
    }
}
