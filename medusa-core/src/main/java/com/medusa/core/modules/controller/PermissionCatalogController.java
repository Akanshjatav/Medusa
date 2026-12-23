package com.medusa.core.modules.controller;

import com.medusa.core.modules.dto.PermissionGroup;
import com.medusa.core.modules.service.PermissionCatalog;
import com.medusa.core.security.CurrentUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class PermissionCatalogController {

    private final PermissionCatalog catalog;

    PermissionCatalogController(PermissionCatalog catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/api/v1/platform/roles/permissions")
    List<PermissionGroup> permissions(@AuthenticationPrincipal CurrentUser caller) {
        return catalog.groups(caller);
    }
}
