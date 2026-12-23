package com.medusa.modules.quality.repository;

import com.medusa.modules.quality.entity.ProductRule;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Offers only queries that name an organization. */
public interface ProductRuleRepository extends Repository<ProductRule, ProductRule.Key> {

    ProductRule saveAndFlush(ProductRule rule);

    Optional<ProductRule> findByOrganizationIdAndProductId(UUID organizationId, UUID productId);

    Page<ProductRule> findByOrganizationIdAndInspectOnReceiptTrue(UUID organizationId, Pageable pageable);

    List<ProductRule> findByOrganizationIdAndProductIdInAndInspectOnReceiptTrue(UUID organizationId,
            Collection<UUID> productIds);
}
