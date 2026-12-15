package com.medusa.core.configuration.controller;

import com.medusa.core.configuration.dto.ConfigurationResponse;
import com.medusa.core.configuration.dto.UpdateConfigurationRequest;
import com.medusa.core.configuration.service.ConfigurationService;
import com.medusa.core.security.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/configurations")
class ConfigurationController {

    private final ConfigurationService service;

    ConfigurationController(ConfigurationService service) {
        this.service = service;
    }

    @GetMapping("/{moduleId}")
    ConfigurationResponse get(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable String moduleId) {
        return service.get(currentUser, moduleId);
    }

    @PutMapping("/{moduleId}")
    ConfigurationResponse update(
            @AuthenticationPrincipal CurrentUser currentUser,
            @PathVariable String moduleId,
            @Valid @RequestBody UpdateConfigurationRequest request) {
        return service.update(currentUser, moduleId, request);
    }
}
