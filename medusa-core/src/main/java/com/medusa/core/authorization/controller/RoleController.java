package com.medusa.core.authorization.controller;

import com.medusa.core.authorization.dto.RoleResponse;
import com.medusa.core.authorization.service.RoleService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/roles")
class RoleController {

    private final RoleService service;

    RoleController(RoleService service) {
        this.service = service;
    }

    @GetMapping
    List<RoleResponse> list() {
        return service.list();
    }
}
