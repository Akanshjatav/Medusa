package com.medusa.modules.supplier.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.supplier.SupplierModule;
import com.medusa.modules.supplier.dto.CreateSupplierCategoryRequest;
import com.medusa.modules.supplier.dto.PageResponse;
import com.medusa.modules.supplier.dto.SupplierCategoryResponse;
import com.medusa.modules.supplier.dto.UpdateSupplierCategoryRequest;
import com.medusa.modules.supplier.service.SupplierCategoryService;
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
@RequestMapping("/api/v1/supplier/categories")
@RequiresActiveModule(SupplierModule.ID)
public class SupplierCategoryController {

    private final SupplierCategoryService service;

    SupplierCategoryController(SupplierCategoryService service) {
        this.service = service;
    }

    /** Searches code and name. */
    @GetMapping
    public PageResponse<SupplierCategoryResponse> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(defaultValue = "code") @Pattern(regexp = "code|name|createdAt") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        return service.list(user, page, size, search,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by("code")));
    }

    @GetMapping("/{id}")
    public SupplierCategoryResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierCategoryResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateSupplierCategoryRequest request) {
        return service.create(user, request);
    }

    @PutMapping("/{id}")
    public SupplierCategoryResponse update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSupplierCategoryRequest request) {
        return service.update(user, id, request);
    }
}
