package com.medusa.modules.supplier.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.supplier.SupplierModule;
import com.medusa.modules.supplier.dto.ProductReference;
import com.medusa.modules.supplier.dto.SupplierProductRequest;
import com.medusa.modules.supplier.dto.SupplierProductResponse;
import com.medusa.modules.supplier.dto.SupplierReference;
import com.medusa.modules.supplier.dto.UnitReference;
import com.medusa.modules.supplier.entity.Supplier;
import com.medusa.modules.supplier.entity.SupplierProduct;
import com.medusa.modules.supplier.repository.SupplierProductRepository;
import com.medusa.modules.supplier.repository.SupplierRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Which products a supplier sells. Products and units are Inventory's and are checked only through
 * {@link ProductLookup} (decision 35).
 */
@Service
public class SupplierProductService {

    /** Products one supplier may sell, also what {@link ProductLookup} gives at a time. */
    static final int MAX_PRODUCTS = 500;

    private final SupplierService suppliers;
    private final SupplierRepository supplierRecords;
    private final SupplierProductRepository products;
    private final ProductLookup lookup;
    private final AuditRecorder audit;

    SupplierProductService(SupplierService suppliers, SupplierRepository supplierRecords,
            SupplierProductRepository products, ProductLookup lookup, AuditRecorder audit) {
        this.suppliers = suppliers;
        this.supplierRecords = supplierRecords;
        this.products = products;
        this.lookup = lookup;
        this.audit = audit;
    }

    /** By product code. */
    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_READ + "')")
    @Transactional(readOnly = true)
    public List<SupplierProductResponse> list(AuthenticatedUser caller, UUID supplierId) {
        Supplier supplier = suppliers.find(caller, supplierId);
        List<SupplierProduct> found = products.findByOrganizationIdAndSupplierId(caller.organizationId(), supplierId);
        Map<UUID, ProductSummary> known = lookup.findAll(caller.organizationId(),
                found.stream().map(SupplierProduct::getProductId).toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
        Map<UUID, Supplier> owner = Map.of(supplier.getId(), supplier);
        return found.stream().map(product -> response(owner, known, product))
                .sorted(Comparator.comparing(response -> response.product().code(),
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    /** The suppliers of a product, by supplier code. A product of another organization has none. */
    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_READ + "')")
    @Transactional(readOnly = true)
    public List<SupplierProductResponse> suppliersOf(AuthenticatedUser caller, UUID productId) {
        List<SupplierProduct> found = products.findByOrganizationIdAndProductId(caller.organizationId(), productId);
        Map<UUID, ProductSummary> known = lookup.find(caller.organizationId(), productId)
                .map(product -> Map.of(product.id(), product)).orElse(Map.of());
        Map<UUID, Supplier> owners = supplierRecords.findByOrganizationIdAndIdIn(caller.organizationId(),
                        found.stream().map(SupplierProduct::getSupplierId).toList()).stream()
                .collect(Collectors.toMap(Supplier::getId, Function.identity()));
        return found.stream().map(product -> response(owners, known, product))
                .sorted(Comparator.comparing(response -> response.supplier().code()))
                .toList();
    }

    /** Adds the product to what the supplier sells, or changes what is known about it. */
    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public SupplierProductResponse save(
            AuthenticatedUser caller, UUID supplierId, UUID productId, SupplierProductRequest request) {
        Supplier supplier = suppliers.find(caller, supplierId);
        ProductSummary product = lookup.find(caller.organizationId(), productId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "The product does not exist."));
        SupplierProduct record = products.findByOrganizationIdAndSupplierIdAndProductId(
                caller.organizationId(), supplierId, productId).orElse(null);
        boolean added = record == null;
        if (added) {
            if (!product.active()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "Product " + product.code() + " is inactive.");
            }
            if (products.countByOrganizationIdAndSupplierId(caller.organizationId(), supplierId) >= MAX_PRODUCTS) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                        "A supplier can sell at most " + MAX_PRODUCTS + " products.");
            }
            record = new SupplierProduct(caller.organizationId(), supplierId, productId);
        }
        if (request.purchaseUnitId() != null && product.unit(request.purchaseUnitId()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "Product " + product.code() + " is not counted in that unit.");
        }
        record.describe(Texts.optional(request.supplierProductCode()), request.leadTimeDays(),
                request.purchaseUnitId(), Texts.optional(request.note()));
        record = products.saveAndFlush(record);
        audit.record(caller, added ? "supplier.product.added" : "supplier.product.changed",
                "supplier:" + supplier.getId(), "product " + product.code());
        return response(Map.of(supplier.getId(), supplier), Map.of(product.id(), product), record);
    }

    @PreAuthorize("hasAuthority('" + SupplierModule.SUPPLIER_MANAGE + "')")
    @Transactional
    public void remove(AuthenticatedUser caller, UUID supplierId, UUID productId) {
        Supplier supplier = suppliers.find(caller, supplierId);
        SupplierProduct record = products.findByOrganizationIdAndSupplierIdAndProductId(
                        caller.organizationId(), supplierId, productId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "The supplier does not sell this product."));
        products.delete(record);
        String code = lookup.find(caller.organizationId(), productId).map(ProductSummary::code)
                .orElse(productId.toString());
        audit.record(caller, "supplier.product.removed", "supplier:" + supplier.getId(), "product " + code);
    }

    private static SupplierProductResponse response(
            Map<UUID, Supplier> suppliers, Map<UUID, ProductSummary> known, SupplierProduct record) {
        Supplier supplier = suppliers.get(record.getSupplierId());
        ProductSummary product = known.get(record.getProductId());
        UnitReference unit = null;
        if (record.getPurchaseUnitId() != null && product != null) {
            unit = product.unit(record.getPurchaseUnitId())
                    .map(SupplierProductService::unit).orElse(null);
        }
        return new SupplierProductResponse(
                new SupplierReference(supplier.getId(), supplier.getCode(), supplier.getName(), supplier.isActive()),
                product == null ? new ProductReference(record.getProductId(), null, null, false)
                        : new ProductReference(product.id(), product.code(), product.name(), product.active()),
                record.getSupplierProductCode(), record.getLeadTimeDays(), unit, record.getNote(),
                record.getUpdatedAt());
    }

    private static UnitReference unit(ProductUnitSummary unit) {
        return new UnitReference(unit.unitId(), unit.code(), unit.name());
    }
}
