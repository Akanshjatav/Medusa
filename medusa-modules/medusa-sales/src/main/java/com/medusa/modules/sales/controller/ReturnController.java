package com.medusa.modules.sales.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.domain.ReturnStatus;
import com.medusa.modules.sales.dto.ReturnListItem;
import com.medusa.modules.sales.dto.ReturnRequest;
import com.medusa.modules.sales.dto.ReturnResponse;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.service.ReturnService;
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
public class ReturnController {

    private final ReturnService returns;

    ReturnController(ReturnService returns) {
        this.returns = returns;
    }

    /** Searches the number and the customer's reference. Newest first unless sorted otherwise. */
    @GetMapping("/returns")
    public PageResponse<ReturnListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) ReturnStatus status,
            @RequestParam(required = false) UUID salesOrderId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|postingDate|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return returns.list(user, page, size, search, status, salesOrderId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/returns/{id}")
    public ReturnResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return returns.get(user, id);
    }

    /** A draft return of goods dispatched for the order; quantities in each product's base unit. */
    @PostMapping("/orders/{orderId}/returns")
    @ResponseStatus(HttpStatus.CREATED)
    public ReturnResponse create(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID orderId,
            @Valid @RequestBody ReturnRequest request) {
        return returns.create(user, orderId, request);
    }

    @PutMapping("/returns/{id}")
    public ReturnResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody ReturnRequest request) {
        return returns.update(user, id, request);
    }

    /** Receives the goods back into stock. Safe to repeat: a posted return is returned unchanged. */
    @PostMapping("/returns/{id}/post")
    public ReturnResponse post(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return returns.post(user, id);
    }

    @PostMapping("/returns/{id}/cancel")
    public ReturnResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return returns.cancel(user, id);
    }
}
