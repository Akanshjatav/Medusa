package com.medusa.modules.sales.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.dto.CreateCustomerRequest;
import com.medusa.modules.sales.dto.CustomerListItem;
import com.medusa.modules.sales.dto.CustomerResponse;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.dto.UpdateCustomerRequest;
import com.medusa.modules.sales.service.CustomerService;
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
@RequestMapping("/api/v1/sales")
@RequiresActiveModule(SalesModule.ID)
public class CustomerController {

    private final CustomerService customers;

    CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    /** Searches code, name and email. Leave out {@code active} for active and inactive customers. */
    @GetMapping("/customers")
    public PageResponse<CustomerListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "code") @Pattern(regexp = "code|name|active|createdAt") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        return customers.list(user, page, size, search, active,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by("code")));
    }

    @GetMapping("/customers/{id}")
    public CustomerResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return customers.get(user, id);
    }

    @PostMapping("/customers")
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateCustomerRequest request) {
        return customers.create(user, request);
    }

    @PutMapping("/customers/{id}")
    public CustomerResponse update(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCustomerRequest request) {
        return customers.update(user, id, request);
    }

    @PostMapping("/customers/{id}/activate")
    public CustomerResponse activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return customers.setActive(user, id, true);
    }

    @PostMapping("/customers/{id}/deactivate")
    public CustomerResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return customers.setActive(user, id, false);
    }
}
