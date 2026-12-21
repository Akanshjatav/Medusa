package com.medusa.modules.inventory.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.dto.CreateProductRequest;
import com.medusa.modules.inventory.dto.PageResponse;
import com.medusa.modules.inventory.dto.ProductListItem;
import com.medusa.modules.inventory.dto.ProductResponse;
import com.medusa.modules.inventory.dto.UpdateProductRequest;
import com.medusa.modules.inventory.service.ProductService;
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

/** No endpoint here changes stock; products only describe what can be stocked. */
@RestController
@RequestMapping("/api/v1/inventory/products")
@RequiresActiveModule(InventoryModule.ID)
public class ProductController {

    private final ProductService service;

    ProductController(ProductService service) {
        this.service = service;
    }

    /** Searches code and name. Leave out {@code active} or {@code categoryId} to not filter by them. */
    @GetMapping
    public PageResponse<ProductListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "code") @Pattern(regexp = "code|name|active|createdAt") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        return service.list(user, page, size, search, active, categoryId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by("code")));
    }

    @GetMapping("/{id}")
    public ProductResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ProductResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateProductRequest request) {
        return service.create(user, request);
    }

    @PutMapping("/{id}")
    public ProductResponse update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateProductRequest request) {
        return service.update(user, id, request);
    }

    @PostMapping("/{id}/activate")
    public ProductResponse activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.setActive(user, id, true);
    }

    @PostMapping("/{id}/deactivate")
    public ProductResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.setActive(user, id, false);
    }
}
