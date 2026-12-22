package com.medusa.modules.supplier.repository;

import com.medusa.modules.supplier.entity.SupplierProduct;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Offers only queries that name an organization. */
public interface SupplierProductRepository extends Repository<SupplierProduct, UUID> {

    SupplierProduct saveAndFlush(SupplierProduct product);

    void delete(SupplierProduct product);

    List<SupplierProduct> findByOrganizationIdAndSupplierId(UUID organizationId, UUID supplierId);

    List<SupplierProduct> findByOrganizationIdAndProductId(UUID organizationId, UUID productId);

    Optional<SupplierProduct> findByOrganizationIdAndSupplierIdAndProductId(
            UUID organizationId, UUID supplierId, UUID productId);

    long countByOrganizationIdAndSupplierId(UUID organizationId, UUID supplierId);
}
