package com.medusa.modules.supplier.service;

import com.medusa.modules.supplier.api.SuppliedProduct;
import com.medusa.modules.supplier.api.SupplierLookup;
import com.medusa.modules.supplier.api.SupplierNotUsableException;
import com.medusa.modules.supplier.api.SupplierSummary;
import com.medusa.modules.supplier.entity.Supplier;
import com.medusa.modules.supplier.entity.SupplierProduct;
import com.medusa.modules.supplier.repository.SupplierProductRepository;
import com.medusa.modules.supplier.repository.SupplierRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The supplier lookup that other modules use (decision 35). */
@Service
@Transactional(readOnly = true)
public class SupplierLookupService implements SupplierLookup {

    private final SupplierRepository suppliers;
    private final SupplierProductRepository products;

    SupplierLookupService(SupplierRepository suppliers, SupplierProductRepository products) {
        this.suppliers = suppliers;
        this.products = products;
    }

    @Override
    public Optional<SupplierSummary> find(UUID organizationId, UUID supplierId) {
        if (organizationId == null || supplierId == null) {
            return Optional.empty();
        }
        return suppliers.findByIdAndOrganizationId(supplierId, organizationId).map(Supplier::summary);
    }

    @Override
    public SupplierSummary requireActive(UUID organizationId, UUID supplierId) {
        SupplierSummary supplier = find(organizationId, supplierId).orElseThrow(
                () -> new SupplierNotUsableException(supplierId, SupplierNotUsableException.Reason.NOT_FOUND));
        if (!supplier.active()) {
            throw new SupplierNotUsableException(supplierId, SupplierNotUsableException.Reason.INACTIVE);
        }
        return supplier;
    }

    @Override
    public Optional<SuppliedProduct> supplied(UUID organizationId, UUID supplierId, UUID productId) {
        Optional<SupplierSummary> supplier = find(organizationId, supplierId);
        if (supplier.isEmpty() || productId == null) {
            return Optional.empty();
        }
        return products.findByOrganizationIdAndSupplierIdAndProductId(organizationId, supplierId, productId)
                .map(record -> supplied(supplier.get(), record));
    }

    @Override
    public List<SuppliedProduct> suppliersOf(UUID organizationId, UUID productId) {
        if (organizationId == null || productId == null) {
            return List.of();
        }
        List<SupplierProduct> found = products.findByOrganizationIdAndProductId(organizationId, productId);
        Map<UUID, Supplier> owners = suppliers.findByOrganizationIdAndIdIn(organizationId,
                        found.stream().map(SupplierProduct::getSupplierId).toList()).stream()
                .collect(Collectors.toMap(Supplier::getId, Function.identity()));
        return found.stream()
                .filter(record -> owners.get(record.getSupplierId()).isActive())
                .map(record -> supplied(owners.get(record.getSupplierId()).summary(), record))
                .sorted(Comparator.comparing(product -> product.supplier().code()))
                .toList();
    }

    private static SuppliedProduct supplied(SupplierSummary supplier, SupplierProduct record) {
        return new SuppliedProduct(supplier, record.getProductId(), record.getSupplierProductCode(),
                record.getLeadTimeDays(), record.getPurchaseUnitId());
    }
}
