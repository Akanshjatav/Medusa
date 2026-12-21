package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.dto.CategoryResponse;
import com.medusa.modules.inventory.dto.CreateCategoryRequest;
import com.medusa.modules.inventory.dto.PageResponse;
import com.medusa.modules.inventory.dto.UpdateCategoryRequest;
import com.medusa.modules.inventory.entity.ProductCategory;
import com.medusa.modules.inventory.repository.ProductCategoryRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Product categories of the caller's own organization. Every change is audited. */
@Service
public class CategoryService {

    private final ProductCategoryRepository categories;
    private final AuditRecorder audit;

    CategoryService(ProductCategoryRepository categories, AuditRecorder audit) {
        this.categories = categories;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> list(
            AuthenticatedUser caller, int page, int size, String search, Sort sort) {
        return PageResponse.from(categories.search(
                caller.organizationId(), Texts.containing(search), PageRequest.of(page, size, sort)),
                CategoryResponse::from);
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_READ + "')")
    @Transactional(readOnly = true)
    public CategoryResponse get(AuthenticatedUser caller, UUID id) {
        return CategoryResponse.from(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public CategoryResponse create(AuthenticatedUser caller, CreateCategoryRequest request) {
        String code = Texts.code(request.code());
        if (categories.existsByOrganizationIdAndCode(caller.organizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another category already has this code.");
        }
        ProductCategory category = categories.saveAndFlush(new ProductCategory(caller.organizationId(), caller.id(),
                code, request.name().strip(), Texts.optional(request.description())));
        audit.record(caller, "inventory.category.created", target(category), "code " + code);
        return CategoryResponse.from(category);
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public CategoryResponse update(AuthenticatedUser caller, UUID id, UpdateCategoryRequest request) {
        ProductCategory category = find(caller, id);
        category.rename(request.name().strip(), Texts.optional(request.description()));
        category = categories.saveAndFlush(category);
        audit.record(caller, "inventory.category.updated", target(category), null);
        return CategoryResponse.from(category);
    }

    private ProductCategory find(AuthenticatedUser caller, UUID id) {
        return categories.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such category."));
    }

    private static String target(ProductCategory category) {
        return "inventory-category:" + category.getId();
    }
}
