package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.ProductCategory;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's categories. */
public interface ProductCategoryRepository extends Repository<ProductCategory, UUID> {

    ProductCategory saveAndFlush(ProductCategory category);

    Optional<ProductCategory> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<ProductCategory> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select c from ProductCategory c
            where c.organizationId = :organizationId
              and (lower(c.code) like :pattern escape '\\' or lower(c.name) like :pattern escape '\\')""")
    Page<ProductCategory> search(
            @Param("organizationId") UUID organizationId, @Param("pattern") String pattern, Pageable pageable);
}
