package com.medusa.modules.sales.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sales.SalesModule;
import com.medusa.modules.sales.domain.SalesOrderStatus;
import com.medusa.modules.sales.dto.ConfirmRequest;
import com.medusa.modules.sales.dto.PageResponse;
import com.medusa.modules.sales.dto.SalesOrderListItem;
import com.medusa.modules.sales.dto.SalesOrderRequest;
import com.medusa.modules.sales.dto.SalesOrderResponse;
import com.medusa.modules.sales.dto.StockAvailability;
import com.medusa.modules.sales.service.SalesOrderService;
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
public class SalesOrderController {

    private final SalesOrderService orders;

    SalesOrderController(SalesOrderService orders) {
        this.orders = orders;
    }

    /** Searches the number and the customer's reference. Newest first unless sorted otherwise. */
    @GetMapping("/orders")
    public PageResponse<SalesOrderListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) SalesOrderStatus status,
            @RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|requestedOn|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return orders.list(user, page, size, search, status, customerId, warehouseId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/orders/{id}")
    public SalesOrderResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.get(user, id);
    }

    @PostMapping("/orders")
    @ResponseStatus(HttpStatus.CREATED)
    public SalesOrderResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody SalesOrderRequest request) {
        return orders.create(user, request);
    }

    @PutMapping("/orders/{id}")
    public SalesOrderResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody SalesOrderRequest request) {
        return orders.update(user, id, request);
    }

    /** Reserves the stock. With {@code "partial": true}, also when some is not available. */
    @PostMapping("/orders/{id}/confirm")
    public SalesOrderResponse confirm(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @RequestBody(required = false) ConfirmRequest request) {
        return orders.confirm(user, id, request != null && request.isPartial());
    }

    /** Reserves what a confirmed order is still short of, as far as stock is available now. */
    @PostMapping("/orders/{id}/reserve")
    public SalesOrderResponse reserve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.reserveShortfall(user, id);
    }

    @PostMapping("/orders/{id}/cancel")
    public SalesOrderResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.cancel(user, id);
    }

    /** Nothing more will be dispatched; what is still reserved is given back. */
    @PostMapping("/orders/{id}/close")
    public SalesOrderResponse close(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.close(user, id);
    }

    /** Stock of the products in the warehouse, for taking an order. At most 100 products. */
    @GetMapping("/availability")
    public List<StockAvailability> availability(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam UUID warehouseId, @RequestParam @Size(min = 1, max = 100) List<UUID> productId) {
        return orders.availability(user, warehouseId, productId);
    }
}
