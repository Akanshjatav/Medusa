package com.medusa.modules.inventory.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.dto.PageResponse;
import com.medusa.modules.inventory.dto.StockDocumentListItem;
import com.medusa.modules.inventory.dto.StockDocumentResponse;
import com.medusa.modules.inventory.dto.StockLevel;
import com.medusa.modules.inventory.dto.StockMovementItem;
import com.medusa.modules.inventory.entity.StockBalance;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.entity.StockMovement;
import com.medusa.modules.inventory.repository.QuantityById;
import com.medusa.modules.inventory.repository.StockBalanceRepository;
import com.medusa.modules.inventory.repository.StockDocumentLineRepository;
import com.medusa.modules.inventory.repository.StockDocumentRepository;
import com.medusa.modules.inventory.repository.StockMovementRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads stock of the caller's organization: levels, the ledger and stock documents. Nothing here
 * changes stock. Quantities are in each product's base unit unless a line says otherwise.
 */
@Service
@PreAuthorize("hasAuthority('" + InventoryModule.STOCK_READ + "')")
@Transactional(readOnly = true)
public class StockQueryService {

    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final StockDocumentRepository documents;
    private final StockDocumentLineRepository lines;
    private final StockViews views;

    StockQueryService(
            StockBalanceRepository balances,
            StockMovementRepository movements,
            StockDocumentRepository documents,
            StockDocumentLineRepository lines,
            StockViews views) {
        this.balances = balances;
        this.movements = movements;
        this.documents = documents;
        this.lines = lines;
        this.views = views;
    }

    /** @param includeZero also stock that was held once and is zero now */
    public PageResponse<StockLevel> levels(AuthenticatedUser caller, UUID productId, UUID warehouseId,
            boolean includeZero, Pageable pageable) {
        UUID organization = caller.organizationId();
        Page<StockBalance> found = balances.search(organization, productId, warehouseId, includeZero, pageable);
        StockViews.Names names = views.names(organization, found.map(StockBalance::getProductId).toSet(),
                found.map(StockBalance::getWarehouseId).toSet());
        return PageResponse.from(found, balance -> new StockLevel(
                names.product(balance.getProductId()), names.warehouse(balance.getWarehouseId()),
                balance.getLocationId(), balance.getOnHand(), balance.getReserved(),
                balance.getOnHand().subtract(balance.getReserved()).max(BigDecimal.ZERO), names.baseUnit(balance.getProductId()),
                balance.getUpdatedAt()));
    }

    /** Newest first. {@code from} and {@code to} are posting dates, inclusive. */
    public PageResponse<StockMovementItem> movements(AuthenticatedUser caller, UUID productId, UUID warehouseId,
            UUID documentId, LocalDate from, LocalDate to, Pageable pageable) {
        UUID organization = caller.organizationId();
        Page<StockMovement> found = movements.search(organization, productId, warehouseId, documentId, from, to, pageable);
        StockViews.Names names = views.names(organization, found.map(StockMovement::getProductId).toSet(),
                found.map(StockMovement::getWarehouseId).toSet());
        Map<UUID, StockDocumentType> types = new HashMap<>();
        for (UUID id : found.map(StockMovement::getDocumentId).toSet()) {
            documents.findByIdAndOrganizationId(id, organization).ifPresent(d -> types.put(id, d.getType()));
        }
        return PageResponse.from(found, movement -> new StockMovementItem(
                movement.getId(), movement.getDocumentId(), types.get(movement.getDocumentId()),
                names.product(movement.getProductId()), names.warehouse(movement.getWarehouseId()),
                movement.getLocationId(), movement.getQuantity(), names.baseUnit(movement.getProductId()),
                movement.getPostingDate(), movement.getPostedAt(), movement.getPostedBy()));
    }

    /** Each filter is left out when null. */
    public PageResponse<StockDocumentListItem> documents(AuthenticatedUser caller, StockDocumentStatus status,
            StockDocumentType type, UUID warehouseId, Pageable pageable) {
        UUID organization = caller.organizationId();
        Page<StockDocument> found = documents.search(organization, status, type, warehouseId, pageable);
        StockViews.Names names = views.names(organization, Set.of(), found.map(StockDocument::getWarehouseId).toSet());
        Set<UUID> reversed = documents.findByOrganizationIdAndReversesIdIn(
                        organization, found.map(StockDocument::getId).toSet()).stream()
                .map(StockDocument::getReversesId).collect(Collectors.toSet());
        Set<UUID> partlyReversed = reversed.isEmpty() ? Set.of() : lines.notReversed(reversed).stream()
                .filter(left -> left.getQuantity().signum() > 0)
                .map(QuantityById::getId).collect(Collectors.toSet());
        return PageResponse.from(found, document -> new StockDocumentListItem(
                document.getId(), document.getType(), document.getStatus(),
                reversed.contains(document.getId()) && !partlyReversed.contains(document.getId()),
                partlyReversed.contains(document.getId()),
                names.warehouse(document.getWarehouseId()), document.getReference(), document.getPostingDate(),
                document.getCreatedAt()));
    }

    /** A document of another organization gives the same answer as one that does not exist. */
    public StockDocumentResponse document(AuthenticatedUser caller, UUID id) {
        return views.document(caller.organizationId(), id);
    }
}
