package com.medusa.modules.sales.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.domain.DispatchStatus;
import com.medusa.modules.sales.dto.DispatchListItem;
import com.medusa.modules.sales.dto.DispatchRequest;
import com.medusa.modules.sales.dto.DispatchResponse;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.service.DispatchService;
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
public class DispatchController {

    private final DispatchService dispatches;

    DispatchController(DispatchService dispatches) {
        this.dispatches = dispatches;
    }

    /** Searches the number and the carrier's reference. Newest first unless sorted otherwise. */
    @GetMapping("/dispatches")
    public PageResponse<DispatchListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) DispatchStatus status,
            @RequestParam(required = false) UUID salesOrderId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|postingDate|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return dispatches.list(user, page, size, search, status, salesOrderId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/dispatches/{id}")
    public DispatchResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return dispatches.get(user, id);
    }

    /** A draft dispatch for a confirmed order; quantities in each product's base unit. */
    @PostMapping("/orders/{orderId}/dispatches")
    @ResponseStatus(HttpStatus.CREATED)
    public DispatchResponse create(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID orderId,
            @Valid @RequestBody DispatchRequest request) {
        return dispatches.create(user, orderId, request);
    }

    @PutMapping("/dispatches/{id}")
    public DispatchResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody DispatchRequest request) {
        return dispatches.update(user, id, request);
    }

    /** Issues the stock. Safe to repeat: a posted dispatch is returned unchanged. */
    @PostMapping("/dispatches/{id}/post")
    public DispatchResponse post(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return dispatches.post(user, id);
    }

    @PostMapping("/dispatches/{id}/cancel")
    public DispatchResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return dispatches.cancel(user, id);
    }
}
