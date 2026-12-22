package com.medusa.modules.procurement.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.procurement.domain.RequisitionStatus;
import com.medusa.modules.procurement.dto.DecisionRequest;
import com.medusa.modules.procurement.dto.OrderFromRequisitionRequest;
import com.medusa.modules.procurement.dto.PageResponse;
import com.medusa.modules.procurement.dto.PurchaseOrderResponse;
import com.medusa.modules.procurement.dto.RequisitionListItem;
import com.medusa.modules.procurement.dto.RequisitionRequest;
import com.medusa.modules.procurement.dto.RequisitionResponse;
import com.medusa.modules.procurement.service.RequisitionService;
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
@RequestMapping("/api/v1/procurement/requisitions")
@RequiresActiveModule(ProcurementModule.ID)
public class RequisitionController {

    private final RequisitionService requisitions;

    RequisitionController(RequisitionService requisitions) {
        this.requisitions = requisitions;
    }

    /** Searches the number. Newest first unless sorted otherwise. */
    @GetMapping
    public PageResponse<RequisitionListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) RequisitionStatus status,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|neededBy|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return requisitions.list(user, page, size, search, status, warehouseId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/{id}")
    public RequisitionResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return requisitions.get(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RequisitionResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody RequisitionRequest request) {
        return requisitions.create(user, request);
    }

    @PutMapping("/{id}")
    public RequisitionResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody RequisitionRequest request) {
        return requisitions.update(user, id, request);
    }

    @PostMapping("/{id}/submit")
    public RequisitionResponse submit(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return requisitions.submit(user, id);
    }

    @PostMapping("/{id}/approve")
    public RequisitionResponse approve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) DecisionRequest request) {
        return requisitions.approve(user, id, request);
    }

    @PostMapping("/{id}/reject")
    public RequisitionResponse reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody(required = false) DecisionRequest request) {
        return requisitions.reject(user, id, request);
    }

    @PostMapping("/{id}/reopen")
    public RequisitionResponse reopen(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return requisitions.reopen(user, id);
    }

    @PostMapping("/{id}/cancel")
    public RequisitionResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return requisitions.cancel(user, id);
    }

    /** Makes a draft purchase order of an approved requisition. */
    @PostMapping("/{id}/order")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseOrderResponse order(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody OrderFromRequisitionRequest request) {
        return requisitions.order(user, id, request);
    }
}
