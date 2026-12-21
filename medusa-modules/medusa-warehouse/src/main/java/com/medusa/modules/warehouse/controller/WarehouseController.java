package com.medusa.modules.warehouse.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.warehouse.WarehouseModule;
import com.medusa.modules.warehouse.dto.CreateWarehouseRequest;
import com.medusa.modules.warehouse.dto.UpdateWarehouseRequest;
import com.medusa.modules.warehouse.dto.WarehousePageResponse;
import com.medusa.modules.warehouse.dto.WarehouseResponse;
import com.medusa.modules.warehouse.service.WarehouseService;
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
@RequestMapping("/api/v1/warehouse/warehouses")
@RequiresActiveModule(WarehouseModule.ID)
public class WarehouseController {

    private final WarehouseService service;

    WarehouseController(WarehouseService service) {
        this.service = service;
    }

    /** Searches code and name. Leave out {@code active} for active and inactive warehouses. */
    @GetMapping
    public WarehousePageResponse list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "code") @Pattern(regexp = "code|name|active|createdAt") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        return service.list(user, page, size, search, active,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by("code")));
    }

    @GetMapping("/{id}")
    public WarehouseResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WarehouseResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateWarehouseRequest request) {
        return service.create(user, request);
    }

    @PutMapping("/{id}")
    public WarehouseResponse update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateWarehouseRequest request) {
        return service.update(user, id, request);
    }

    @PostMapping("/{id}/activate")
    public WarehouseResponse activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.setActive(user, id, true);
    }

    @PostMapping("/{id}/deactivate")
    public WarehouseResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.setActive(user, id, false);
    }
}
