package com.medusa.modules.inventory.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.dto.ReverseStockRequest;
import com.medusa.modules.inventory.dto.StockAdjustmentRequest;
import com.medusa.modules.inventory.dto.StockDocumentResponse;
import com.medusa.modules.inventory.dto.StockMoveRequest;
import com.medusa.modules.inventory.service.StockCommandService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * The only endpoints that change stock. Each needs an {@code Idempotency-Key} header, a new random
 * value per user action, such as a UUID: sending the same request again with the same key returns
 * the first result, and using the key for a different request answers 409.
 */
@RestController
@RequestMapping("/api/v1/inventory")
@RequiresActiveModule(InventoryModule.ID)
public class StockCommandController {

    private static final String KEY = "Idempotency-Key";

    private final StockCommandService service;

    StockCommandController(StockCommandService service) {
        this.service = service;
    }

    @PostMapping("/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public StockDocumentResponse receive(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(KEY) String key,
            @Valid @RequestBody StockMoveRequest request) {
        return service.receive(user, key, request);
    }

    @PostMapping("/issues")
    @ResponseStatus(HttpStatus.CREATED)
    public StockDocumentResponse issue(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(KEY) String key,
            @Valid @RequestBody StockMoveRequest request) {
        return service.issue(user, key, request);
    }

    @PostMapping("/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    public StockDocumentResponse adjust(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(KEY) String key,
            @Valid @RequestBody StockAdjustmentRequest request) {
        return service.adjust(user, key, request);
    }

    /** Posts a draft. */
    @PostMapping("/stock-documents/{id}/post")
    public StockDocumentResponse post(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(KEY) String key,
            @PathVariable UUID id) {
        return service.post(user, key, id);
    }

    /** Cancels a draft. */
    @PostMapping("/stock-documents/{id}/cancel")
    public StockDocumentResponse cancel(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(KEY) String key,
            @PathVariable UUID id) {
        return service.cancel(user, key, id);
    }

    /** Undoes a posted document with a new one, and returns the new one. */
    @PostMapping("/stock-documents/{id}/reverse")
    @ResponseStatus(HttpStatus.CREATED)
    public StockDocumentResponse reverse(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(KEY) String key,
            @PathVariable UUID id,
            @Valid @RequestBody ReverseStockRequest request) {
        return service.reverse(user, key, id, request);
    }
}
