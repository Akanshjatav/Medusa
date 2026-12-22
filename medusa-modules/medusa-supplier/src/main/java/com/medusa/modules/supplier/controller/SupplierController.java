package com.medusa.modules.supplier.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.supplier.SupplierModule;
import com.medusa.modules.supplier.dto.CreateSupplierRequest;
import com.medusa.modules.supplier.dto.PageResponse;
import com.medusa.modules.supplier.dto.SupplierListItem;
import com.medusa.modules.supplier.dto.SupplierProductRequest;
import com.medusa.modules.supplier.dto.SupplierProductResponse;
import com.medusa.modules.supplier.dto.SupplierResponse;
import com.medusa.modules.supplier.dto.UpdateSupplierRequest;
import com.medusa.modules.supplier.service.SupplierProductService;
import com.medusa.modules.supplier.service.SupplierService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

@RestController
@RequestMapping("/api/v1/supplier")
@RequiresActiveModule(SupplierModule.ID)
public class SupplierController {

    private final SupplierService suppliers;
    private final SupplierProductService products;

    SupplierController(SupplierService suppliers, SupplierProductService products) {
        this.suppliers = suppliers;
        this.products = products;
    }

    /** Searches code and name. Leave out {@code active} for active and inactive suppliers. */
    @GetMapping("/suppliers")
    public PageResponse<SupplierListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(defaultValue = "code") @Pattern(regexp = "code|name|active|createdAt") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        return suppliers.list(user, page, size, search, active, categoryId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by("code")));
    }

    @GetMapping("/suppliers/{id}")
    public SupplierResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return suppliers.get(user, id);
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    public SupplierResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateSupplierRequest request) {
        return suppliers.create(user, request);
    }

    @PutMapping("/suppliers/{id}")
    public SupplierResponse update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSupplierRequest request) {
        return suppliers.update(user, id, request);
    }

    @PostMapping("/suppliers/{id}/activate")
    public SupplierResponse activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return suppliers.setActive(user, id, true);
    }

    @PostMapping("/suppliers/{id}/deactivate")
    public SupplierResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return suppliers.setActive(user, id, false);
    }

    /** The products the supplier sells, by product code. */
    @GetMapping("/suppliers/{id}/products")
    public List<SupplierProductResponse> products(
            @AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return products.list(user, id);
    }

    /** Adds a product the supplier sells, or changes what is known about it. */
    @PutMapping("/suppliers/{id}/products/{productId}")
    public SupplierProductResponse saveProduct(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @PathVariable UUID productId,
            @Valid @RequestBody SupplierProductRequest request) {
        return products.save(user, id, productId, request);
    }

    @DeleteMapping("/suppliers/{id}/products/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeProduct(
            @AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id, @PathVariable UUID productId) {
        products.remove(user, id, productId);
    }

    /** The suppliers that sell a product, by supplier code. */
    @GetMapping("/product-suppliers")
    public List<SupplierProductResponse> suppliersOf(
            @AuthenticationPrincipal AuthenticatedUser user, @RequestParam UUID productId) {
        return products.suppliersOf(user, productId);
    }
}
