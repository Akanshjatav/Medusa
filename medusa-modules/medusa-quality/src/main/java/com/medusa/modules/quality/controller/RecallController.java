package com.medusa.modules.quality.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.domain.RecallStatus;
import com.medusa.modules.quality.dto.PageResponse;
import com.medusa.modules.quality.dto.RecallCloseRequest;
import com.medusa.modules.quality.dto.RecallListItem;
import com.medusa.modules.quality.dto.RecallRequest;
import com.medusa.modules.quality.dto.RecallResponse;
import com.medusa.modules.quality.service.RecallService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/quality/recalls")
@RequiresActiveModule(QualityModule.ID)
public class RecallController {

    private final RecallService recalls;

    RecallController(RecallService recalls) {
        this.recalls = recalls;
    }

    /** Newest first. */
    @GetMapping
    public PageResponse<RecallListItem> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) RecallStatus status,
            @RequestParam(required = false) UUID productId) {
        return recalls.list(user, page, size, status, productId);
    }

    /** With the customers who received the product in the recall's dates, read from Sales now. */
    @GetMapping("/{id}")
    public RecallResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return recalls.get(user, id);
    }

    /** Blocks the product's free stock in the warehouses named. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecallResponse open(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RecallRequest request) {
        return recalls.open(user, request);
    }

    /** Releases or scraps the blocked stock. Safe to repeat: a closed recall is returned unchanged. */
    @PostMapping("/{id}/close")
    public RecallResponse close(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody RecallCloseRequest request) {
        return recalls.close(user, id, request);
    }
}
