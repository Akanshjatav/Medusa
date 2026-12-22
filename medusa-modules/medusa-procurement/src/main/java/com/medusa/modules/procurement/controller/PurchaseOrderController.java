package com.medusa.modules.procurement.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import com.medusa.modules.procurement.dto.DecisionRequest;
import com.medusa.modules.procurement.dto.PageResponse;
import com.medusa.modules.procurement.dto.PurchaseOrderListItem;
import com.medusa.modules.procurement.dto.PurchaseOrderRequest;
import com.medusa.modules.procurement.dto.PurchaseOrderResponse;
import com.medusa.modules.procurement.service.PurchaseOrderService;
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
@RequestMapping("/api/v1/procurement/purchase-orders")
@RequiresActiveModule(ProcurementModule.ID)
public class PurchaseOrderController {

    private final PurchaseOrderService orders;

    PurchaseOrderController(PurchaseOrderService orders) {
        this.orders = orders;
    }

    /** Searches the number and the supplier's reference. Newest first unless sorted otherwise. */
    @GetMapping
    public PageResponse<PurchaseOrderListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) PurchaseOrderStatus status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|expectedOn|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return orders.list(user, page, size, search, status, supplierId, warehouseId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/{id}")
    public PurchaseOrderResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.get(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody PurchaseOrderRequest request) {
        return orders.create(user, request);
    }

    @PutMapping("/{id}")
    public PurchaseOrderResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody PurchaseOrderRequest request) {
        return orders.update(user, id, request);
    }

    @PostMapping("/{id}/submit")
    public PurchaseOrderResponse submit(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.submit(user, id);
    }

    @PostMapping("/{id}/approve")
    public PurchaseOrderResponse approve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) DecisionRequest request) {
        return orders.approve(user, id, request);
    }

    @PostMapping("/{id}/reject")
    public PurchaseOrderResponse reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) DecisionRequest request) {
        return orders.reject(user, id, request);
    }

    @PostMapping("/{id}/reopen")
    public PurchaseOrderResponse reopen(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.reopen(user, id);
    }

    @PostMapping("/{id}/cancel")
    public PurchaseOrderResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.cancel(user, id);
    }

    /** The approved order was sent to the supplier. */
    @PostMapping("/{id}/order")
    public PurchaseOrderResponse order(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.order(user, id);
    }

    /** Nothing more is expected from the supplier. */
    @PostMapping("/{id}/close")
    public PurchaseOrderResponse close(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return orders.close(user, id);
    }
}
