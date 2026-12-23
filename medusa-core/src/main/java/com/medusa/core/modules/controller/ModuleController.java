package com.medusa.core.modules.controller;

import com.medusa.core.modules.dto.ModuleDetailResponse;
import com.medusa.core.modules.dto.ModuleResponse;
import com.medusa.core.modules.service.ModuleLifecycleService;
import com.medusa.core.security.CurrentUser;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/modules")
class ModuleController {

    private final ModuleLifecycleService service;

    ModuleController(ModuleLifecycleService service) {
        this.service = service;
    }

    @GetMapping
    List<ModuleResponse> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    ModuleDetailResponse detail(@PathVariable String id) {
        return service.detail(id);
    }

    @PostMapping("/{id}/activate")
    ModuleResponse activate(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable String id) {
        return service.activate(currentUser, id);
    }

    @PostMapping("/{id}/deactivate")
    ModuleResponse deactivate(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable String id) {
        return service.deactivate(currentUser, id);
    }
}
