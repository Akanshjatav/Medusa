package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.Product;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's products. */
public interface ProductRepository extends Repository<Product, UUID> {

    Product saveAndFlush(Product product);

    Optional<Product> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Product> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    /**
     * @param active null for all products
     * @param categoryId null for every category
     * @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped
     */
    @Query("""
            select p from Product p
            where p.organizationId = :organizationId
              and (:active is null or p.active = :active)
              and (:categoryId is null or p.categoryId = :categoryId)
              and (lower(p.code) like :pattern escape '\\' or lower(p.name) like :pattern escape '\\')""")
    Page<Product> search(
            @Param("organizationId") UUID organizationId,
            @Param("active") Boolean active,
            @Param("categoryId") UUID categoryId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
