package com.medusa.modules.procurement.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.procurement.domain.GoodsReceiptStatus;
import com.medusa.modules.procurement.dto.GoodsReceiptListItem;
import com.medusa.modules.procurement.dto.GoodsReceiptRequest;
import com.medusa.modules.procurement.dto.GoodsReceiptResponse;
import com.medusa.modules.procurement.dto.PageResponse;
import com.medusa.modules.procurement.service.GoodsReceiptService;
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
@RequestMapping("/api/v1/procurement")
@RequiresActiveModule(ProcurementModule.ID)
public class GoodsReceiptController {

    private final GoodsReceiptService receipts;

    GoodsReceiptController(GoodsReceiptService receipts) {
        this.receipts = receipts;
    }

    /** Searches the number and the delivery note. Newest first unless sorted otherwise. */
    @GetMapping("/goods-receipts")
    public PageResponse<GoodsReceiptListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) GoodsReceiptStatus status,
            @RequestParam(required = false) UUID purchaseOrderId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|postingDate|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return receipts.list(user, page, size, search, status, purchaseOrderId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/goods-receipts/{id}")
    public GoodsReceiptResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return receipts.get(user, id);
    }

    /** A draft receipt for an order sent to the supplier. */
    @PostMapping("/purchase-orders/{id}/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public GoodsReceiptResponse create(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody GoodsReceiptRequest request) {
        return receipts.create(user, id, request);
    }

    @PutMapping("/goods-receipts/{id}")
    public GoodsReceiptResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody GoodsReceiptRequest request) {
        return receipts.update(user, id, request);
    }

    @PostMapping("/goods-receipts/{id}/cancel")
    public GoodsReceiptResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return receipts.cancel(user, id);
    }

    /** Receives the stock. Safe to repeat: a posted receipt is returned as it is. */
    @PostMapping("/goods-receipts/{id}/post")
    public GoodsReceiptResponse post(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return receipts.post(user, id);
    }
}
