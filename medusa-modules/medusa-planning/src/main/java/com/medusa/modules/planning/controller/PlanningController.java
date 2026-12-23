package com.medusa.modules.planning.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.planning.PlanningModule;
import com.medusa.modules.planning.dto.PageResponse;
import com.medusa.modules.planning.dto.ReorderRequest;
import com.medusa.modules.planning.dto.ReorderResponse;
import com.medusa.modules.planning.dto.StockPlanRequest;
import com.medusa.modules.planning.dto.StockPlanResponse;
import com.medusa.modules.planning.dto.Suggestions;
import com.medusa.modules.planning.service.PlanningService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/v1/planning")
@RequiresActiveModule(PlanningModule.ID)
public class PlanningController {

    private final PlanningService planning;

    PlanningController(PlanningService planning) {
        this.planning = planning;
    }

    @GetMapping("/stock-plans")
    public PageResponse<StockPlanResponse> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(required = false) UUID productId) {
        return planning.list(user, page, size, warehouseId, productId);
    }

    @GetMapping("/stock-plans/{warehouseId}/{productId}")
    public StockPlanResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID warehouseId,
            @PathVariable UUID productId) {
        return planning.get(user, warehouseId, productId);
    }

    /** Creates or replaces the plan; quantities in the product's base unit. */
    @PutMapping("/stock-plans/{warehouseId}/{productId}")
    public StockPlanResponse set(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID warehouseId,
            @PathVariable UUID productId, @Valid @RequestBody StockPlanRequest request) {
        return planning.set(user, warehouseId, productId, request);
    }

    @DeleteMapping("/stock-plans/{warehouseId}/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID warehouseId,
            @PathVariable UUID productId) {
        planning.delete(user, warehouseId, productId);
    }

    /** Worked out now from stock, open purchase orders and requisitions. */
    @GetMapping("/suggestions")
    public Suggestions suggestions(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam UUID warehouseId) {
        return planning.suggestions(user, warehouseId);
    }

    /** Turns suggestions into one draft purchase requisition. */
    @PostMapping("/suggestions/requisition")
    @ResponseStatus(HttpStatus.CREATED)
    public ReorderResponse reorder(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody ReorderRequest request) {
        return planning.reorder(user, request);
    }
}
