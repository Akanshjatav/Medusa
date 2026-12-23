package com.medusa.modules.quality.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.dto.PageResponse;
import com.medusa.modules.quality.dto.ProductRuleRequest;
import com.medusa.modules.quality.dto.ProductRuleResponse;
import com.medusa.modules.quality.service.ProductRuleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/quality/product-rules")
@RequiresActiveModule(QualityModule.ID)
public class ProductRuleController {

    private final ProductRuleService rules;

    ProductRuleController(ProductRuleService rules) {
        this.rules = rules;
    }

    /** The products inspected on receipt, most recently changed first. */
    @GetMapping
    public PageResponse<ProductRuleResponse> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return rules.list(user, page, size);
    }

    /** Any product of the organization; one without a rule is not inspected on receipt. */
    @GetMapping("/{productId}")
    public ProductRuleResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID productId) {
        return rules.get(user, productId);
    }

    /** Applies to receipts posted from now on. */
    @PutMapping("/{productId}")
    public ProductRuleResponse set(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID productId,
            @Valid @RequestBody ProductRuleRequest request) {
        return rules.set(user, productId, request);
    }
}
