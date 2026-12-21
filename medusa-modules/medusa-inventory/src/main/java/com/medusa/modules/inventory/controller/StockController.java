package com.medusa.modules.inventory.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.dto.PageResponse;
import com.medusa.modules.inventory.dto.StockDocumentListItem;
import com.medusa.modules.inventory.dto.StockDocumentResponse;
import com.medusa.modules.inventory.dto.StockLevel;
import com.medusa.modules.inventory.dto.StockMovementItem;
import com.medusa.modules.inventory.service.StockQueryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.JpaSort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only stock: balances, the movement ledger and stock documents (decision 28). Stock changes
 * only through {@link StockCommandController}.
 */
@RestController
@RequestMapping("/api/v1/inventory")
@RequiresActiveModule(InventoryModule.ID)
public class StockController {

    private final StockQueryService service;

    StockController(StockQueryService service) {
        this.service = service;
    }

    /** Stock that is zero now is left out unless {@code includeZero} is true. */
    @GetMapping("/balances")
    public PageResponse<StockLevel> levels(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "false") boolean includeZero,
            @RequestParam(defaultValue = "product") @Pattern(regexp = "product|onHand|updatedAt") String sort,
            @RequestParam(defaultValue = "asc") @Pattern(regexp = "asc|desc") String direction) {
        Sort.Direction order = Sort.Direction.fromString(direction);
        Sort sorting = switch (sort) {
            case "product" -> JpaSort.unsafe(order, "p.code");
            default -> Sort.by(order, sort);
        };
        return service.levels(user, productId, warehouseId, includeZero,
                PageRequest.of(page, size, sorting.and(Sort.by("id"))));
    }

    /** Newest first, unless {@code direction} is asc. Dates are posting dates, inclusive. */
    @GetMapping("/movements")
    public PageResponse<StockMovementItem> movements(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID documentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        Sort.Direction order = Sort.Direction.fromString(direction);
        return service.movements(user, productId, warehouseId, documentId, from, to,
                PageRequest.of(page, size, Sort.by(order, "postedAt").and(Sort.by(order, "id"))));
    }

    /** Newest first by default. Each filter is left out when not given. */
    @GetMapping("/stock-documents")
    public PageResponse<StockDocumentListItem> documents(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) StockDocumentStatus status,
            @RequestParam(required = false) StockDocumentType type,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "createdAt|postingDate|type|status") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return service.documents(user, status, type, warehouseId, PageRequest.of(page, size,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "id"))));
    }

    @GetMapping("/stock-documents/{id}")
    public StockDocumentResponse document(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.document(user, id);
    }
}
