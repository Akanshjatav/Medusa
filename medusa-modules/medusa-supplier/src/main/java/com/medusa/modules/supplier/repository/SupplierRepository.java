package com.medusa.modules.supplier.repository;

import com.medusa.modules.supplier.entity.Supplier;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's suppliers. */
public interface SupplierRepository extends Repository<Supplier, UUID> {

    Supplier saveAndFlush(Supplier supplier);

    Optional<Supplier> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Supplier> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    long countByOrganizationIdAndCategoryId(UUID organizationId, UUID categoryId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select s from Supplier s
            where s.organizationId = :organizationId
              and (:active is null or s.active = :active)
              and (:categoryId is null or s.categoryId = :categoryId)
              and (lower(s.code) like :pattern escape '\\' or lower(s.name) like :pattern escape '\\')""")
    Page<Supplier> search(
            @Param("organizationId") UUID organizationId,
            @Param("active") Boolean active,
            @Param("categoryId") UUID categoryId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
