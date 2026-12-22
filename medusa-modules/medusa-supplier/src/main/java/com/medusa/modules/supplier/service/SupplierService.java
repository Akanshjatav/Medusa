package com.medusa.modules.supplier.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.supplier.SupplierModule;
import com.medusa.modules.supplier.dto.CategoryReference;
import com.medusa.modules.supplier.dto.CreateSupplierRequest;
import com.medusa.modules.supplier.dto.PageResponse;
import com.medusa.modules.supplier.dto.SupplierListItem;
import com.medusa.modules.supplier.dto.SupplierResponse;
import com.medusa.modules.supplier.dto.UpdateSupplierRequest;
import com.medusa.modules.supplier.entity.Supplier;
import com.medusa.modules.supplier.entity.SupplierCategory;
import com.medusa.modules.supplier.entity.SupplierDetails;
import com.medusa.modules.supplier.repository.SupplierCategoryRepository;
import com.medusa.modules.supplier.repository.SupplierProductRepository;
import com.medusa.modules.supplier.repository.SupplierRepository;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Works only with the suppliers of the caller's own organization. Every change is audited. */
@Service
public class SupplierService {

    private final SupplierRepository suppliers;
    private final SupplierCategoryRepository categories;
    private final SupplierProductRepository products;
    private final AuditRecorder audit;

    SupplierService(SupplierRepository suppliers, SupplierCategoryRepository categories,
            SupplierProductRepository products, AuditRecorder audit) {
        this.suppliers = suppliers;
        this.categories = categories;
        this.products = products;
        this.audit = audit;
    }

    /** Searches code and name. @param active null for all; @param categoryId null for any */
    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<SupplierListItem> list(AuthenticatedUser caller, int page, int size, String search,
            Boolean active, UUID categoryId, Sort sort) {
        Page<Supplier> found = suppliers.search(caller.organizationId(), active, categoryId,
                Texts.containing(search), PageRequest.of(page, size, sort));
        Map<UUID, CategoryReference> references = categories.findByOrganizationIdAndIdIn(caller.organizationId(),
                        found.stream().map(Supplier::getCategoryId).filter(Objects::nonNull).toList()).stream()
                .collect(Collectors.toMap(SupplierCategory::getId, SupplierService::reference));
        return PageResponse.from(found, supplier -> SupplierListItem.from(supplier,
                supplier.getCategoryId() == null ? null : references.get(supplier.getCategoryId())));
    }

    /** A supplier of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_READ + "')")
    @Transactional(readOnly = true)
    public SupplierResponse get(AuthenticatedUser caller, UUID id) {
        return response(caller, find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public SupplierResponse create(AuthenticatedUser caller, CreateSupplierRequest request) {
        String code = Texts.code(request.code());
        if (suppliers.existsByOrganizationIdAndCode(caller.organizationId(), code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another supplier already has this code.");
        }
        Supplier supplier = new Supplier(caller.organizationId(), caller.id(), code);
        supplier.describe(details(caller, request.details()));
        supplier = suppliers.saveAndFlush(supplier);
        audit.record(caller, "supplier.created", target(supplier), "code " + code);
        return response(caller, supplier);
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public SupplierResponse update(AuthenticatedUser caller, UUID id, UpdateSupplierRequest request) {
        Supplier supplier = find(caller, id);
        supplier.describe(details(caller, request));
        supplier = suppliers.saveAndFlush(supplier);
        audit.record(caller, "supplier.updated", target(supplier), null);
        return response(caller, supplier);
    }

    /** Changing to the state it already has does nothing and records nothing. */
    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public SupplierResponse setActive(AuthenticatedUser caller, UUID id, boolean active) {
        Supplier supplier = find(caller, id);
        if (supplier.isActive() != active) {
            supplier.setActive(active);
            supplier = suppliers.saveAndFlush(supplier);
            audit.record(caller, active ? "supplier.activated" : "supplier.deactivated", target(supplier), null);
        }
        return response(caller, supplier);
    }

    Supplier find(AuthenticatedUser caller, UUID id) {
        return suppliers.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such supplier."));
    }

    private SupplierDetails details(AuthenticatedUser caller, UpdateSupplierRequest request) {
        if (request.categoryId() != null
                && categories.findByIdAndOrganizationId(request.categoryId(), caller.organizationId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The supplier category does not exist.");
        }
        String email = Texts.optional(request.email());
        return new SupplierDetails(request.name().strip(), request.categoryId(),
                Texts.optional(request.contactName()), email == null ? null : email.toLowerCase(Locale.ROOT),
                Texts.optional(request.phone()), Texts.optional(request.address()),
                Texts.optional(request.taxNumber()), request.paymentTermsDays(), Texts.optional(request.notes()));
    }

    private SupplierResponse response(AuthenticatedUser caller, Supplier supplier) {
        CategoryReference category = supplier.getCategoryId() == null ? null
                : categories.findByIdAndOrganizationId(supplier.getCategoryId(), caller.organizationId())
                        .map(SupplierService::reference).orElse(null);
        return SupplierResponse.from(supplier, category,
                products.countByOrganizationIdAndSupplierId(caller.organizationId(), supplier.getId()));
    }

    private static CategoryReference reference(SupplierCategory category) {
        return new CategoryReference(category.getId(), category.getCode(), category.getName());
    }

    private static String target(Supplier supplier) {
        return "supplier:" + supplier.getId();
    }
}
