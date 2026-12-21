package com.medusa.modules.inventory.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.dto.RepairStockTotalRequest;
import com.medusa.modules.inventory.dto.StockCheckReport;
import com.medusa.modules.inventory.service.StockCheckService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Checks stock totals against the movement ledger and repairs them (decision 30). */
@RestController
@RequestMapping("/api/v1/inventory/reconciliation")
@RequiresActiveModule(InventoryModule.ID)
public class StockCheckController {

    private final StockCheckService service;

    StockCheckController(StockCheckService service) {
        this.service = service;
    }

    /** Reports every stock total that is not the sum of its movements. Changes nothing. */
    @GetMapping
    public StockCheckReport check(@AuthenticationPrincipal AuthenticatedUser user) {
        return service.check(user);
    }

    /** Sets one wrong total to the sum of its movements. No stock moves. */
    @PostMapping("/repairs")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void repair(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody RepairStockTotalRequest request) {
        service.repair(user, request);
    }
}
