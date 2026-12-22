package com.medusa.modules.supplier.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.supplier.SupplierModule;
import com.medusa.modules.supplier.dto.CreateSupplierCategoryRequest;
import com.medusa.modules.supplier.dto.PageResponse;
import com.medusa.modules.supplier.dto.SupplierCategoryResponse;
import com.medusa.modules.supplier.dto.UpdateSupplierCategoryRequest;
import com.medusa.modules.supplier.entity.SupplierCategory;
import com.medusa.modules.supplier.repository.SupplierCategoryRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Works only with the categories of the caller's own organization. Every change is audited. */
@Service
public class SupplierCategoryService {

    private final SupplierCategoryRepository categories;
    private final AuditRecorder audit;

    SupplierCategoryService(SupplierCategoryRepository categories, AuditRecorder audit) {
        this.categories = categories;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<SupplierCategoryResponse> list(
            AuthenticatedUser caller, int page, int size, String search, Sort sort) {
        return PageResponse.from(categories.search(caller.organizationId(), Texts.containing(search),
                PageRequest.of(page, size, sort)), SupplierCategoryResponse::from);
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_READ + "')")
    @Transactional(readOnly = true)
    public SupplierCategoryResponse get(AuthenticatedUser caller, UUID id) {
        return SupplierCategoryResponse.from(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public SupplierCategoryResponse create(AuthenticatedUser caller, CreateSupplierCategoryRequest request) {
        String code = Texts.code(request.code());
        if (categories.existsByOrganizationIdAndCode(caller.organizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another supplier category already has this code.");
        }
        SupplierCategory category = categories.saveAndFlush(new SupplierCategory(caller.organizationId(),
                caller.id(), code, request.name().strip(), Texts.optional(request.description())));
        audit.record(caller, "supplier.category.created", target(category), "code " + code);
        return SupplierCategoryResponse.from(category);
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public SupplierCategoryResponse update(AuthenticatedUser caller, UUID id, UpdateSupplierCategoryRequest request) {
        SupplierCategory category = find(caller, id);
        category.rename(request.name().strip(), Texts.optional(request.description()));
        category = categories.saveAndFlush(category);
        audit.record(caller, "supplier.category.updated", target(category), null);
        return SupplierCategoryResponse.from(category);
    }

    private SupplierCategory find(AuthenticatedUser caller, UUID id) {
        return categories.findByIdAndOrganizationId(id, caller.organizationId()).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such supplier category."));
    }

    private static String target(SupplierCategory category) {
        return "supplier-category:" + category.getId();
    }
}
