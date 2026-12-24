package com.medusa.core.system.controller;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.core.system.dto.SystemHealthResponse;
import com.medusa.core.system.service.SystemHealthService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The System health page's data (decision 61). The public health check stays up or down only. */
@RestController
@RequestMapping("/api/v1/platform/system/health")
public class SystemHealthController {

    private final SystemHealthService health;

    SystemHealthController(SystemHealthService health) {
        this.health = health;
    }

    @GetMapping
    public SystemHealthResponse check(@AuthenticationPrincipal AuthenticatedUser user) {
        return health.check(user);
    }
}
