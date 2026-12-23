package com.medusa.modules.quality.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.dto.PageResponse;
import com.medusa.modules.quality.dto.ProductReference;
import com.medusa.modules.quality.dto.ProductRuleRequest;
import com.medusa.modules.quality.dto.ProductRuleResponse;
import com.medusa.modules.quality.entity.ProductRule;
import com.medusa.modules.quality.repository.ProductRuleRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Which products must be inspected on receipt (decision 46). */
@Service
public class ProductRuleService {

    private final ProductRuleRepository rules;
    private final ProductLookup products;
    private final AuditRecorder audit;
    private final Clock clock;

    ProductRuleService(ProductRuleRepository rules, ProductLookup products, AuditRecorder audit, Clock clock) {
        this.rules = rules;
        this.products = products;
        this.audit = audit;
        this.clock = clock;
    }

    /** The products that are inspected on receipt. */
    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<ProductRuleResponse> list(AuthenticatedUser caller, int page, int size) {
        Page<ProductRule> found = rules.findByOrganizationIdAndInspectOnReceiptTrue(caller.organizationId(),
                PageRequest.of(page, size, Sort.by("updatedAt").descending()));
        Map<UUID, ProductSummary> known = products.findAll(caller.organizationId(),
                found.map(ProductRule::getProductId).toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
        return PageResponse.from(found, rule -> response(known.get(rule.getProductId()), rule.getProductId(), rule));
    }

    @PreAuthorize("hasAuthority('" + QualityModule.INSPECTION_READ + "')")
    @Transactional(readOnly = true)
    public ProductRuleResponse get(AuthenticatedUser caller, UUID productId) {
        ProductSummary product = products.find(caller.organizationId(), productId).orElseThrow(ProductRuleService::notFound);
        return response(product, productId, rules.findByOrganizationIdAndProductId(caller.organizationId(), productId)
                .orElse(null));
    }

    @PreAuthorize("hasAuthority('" + QualityModule.RULE_MANAGE + "')")
    @Transactional
    public ProductRuleResponse set(AuthenticatedUser caller, UUID productId, ProductRuleRequest request) {
        UUID organizationId = caller.organizationId();
        ProductSummary product = products.find(organizationId, productId).orElseThrow(ProductRuleService::notFound);
        ProductRule rule = rules.findByOrganizationIdAndProductId(organizationId, productId)
                .orElseGet(() -> new ProductRule(organizationId, productId));
        String note = request.note() == null || request.note().isBlank() ? null : request.note().strip();
        rule.change(request.inspectOnReceipt(), note, caller.id(), clock.instant().truncatedTo(ChronoUnit.MICROS));
        rule = rules.saveAndFlush(rule);
        audit.record(caller, "quality.rule.changed", "inventory-product:" + productId,
                product.code() + (request.inspectOnReceipt() ? " is inspected on receipt" : " is not inspected on receipt"));
        return response(product, productId, rule);
    }

    /** Of {@code productIds}, those inspected on receipt. */
    @Transactional(readOnly = true)
    Set<UUID> inspectedOnReceipt(UUID organizationId, Set<UUID> productIds) {
        return rules.findByOrganizationIdAndProductIdInAndInspectOnReceiptTrue(organizationId, productIds).stream()
                .map(ProductRule::getProductId).collect(Collectors.toSet());
    }

    private static ProductRuleResponse response(ProductSummary product, UUID productId, ProductRule rule) {
        ProductReference reference = product == null ? new ProductReference(productId, null, null, false)
                : new ProductReference(productId, product.code(), product.name(), product.active());
        return rule == null ? new ProductRuleResponse(reference, false, null, null, null)
                : new ProductRuleResponse(reference, rule.isInspectOnReceipt(), rule.getNote(), rule.getUpdatedAt(),
                        rule.getUpdatedBy());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such product.");
    }
}
